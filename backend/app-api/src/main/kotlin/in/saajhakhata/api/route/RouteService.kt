package `in`.saajhakhata.api.route

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.persist.repository.DebtorItemRepository
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.IntentRepository
import `in`.saajhakhata.persist.repository.ItemRepository
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.SkipWindowRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Service
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Service
class RouteService(
    private val debtorRepository: DebtorRepository,
    private val membershipRepository: MembershipRepository,
    private val itemRepository: ItemRepository,
    private val debtorItemRepository: DebtorItemRepository,
    private val ledgerEntryRepository: LedgerEntryRepository,
    private val skipWindowRepository: SkipWindowRepository,
    private val intentRepository: IntentRepository,
    private val objectMapper: ObjectMapper,
    @Autowired(required = false) private val redisTemplate: StringRedisTemplate? = null,
    private val clock: Clock = Clock.systemUTC()
) {
    private val logger = LoggerFactory.getLogger(RouteService::class.java)
    private val istZone = ZoneId.of("Asia/Kolkata")

    // In-memory route cache for lightweight testing or when Redis is absent
    private val localRouteCache = ConcurrentHashMap<String, String>()

    fun getRoute(tenantId: UUID, serviceDate: LocalDate): Pair<RouteResponse, String> {
        val nowIst = ZonedDateTime.ofInstant(clock.instant(), istZone)
        val todayIst = nowIst.toLocalDate()

        if (serviceDate.isAfter(todayIst.plusDays(14))) {
            throw IllegalArgumentException("service_date cannot be more than 14 days in the future")
        }
        if (serviceDate.isBefore(todayIst.minusDays(31))) {
            throw IllegalArgumentException("service_date cannot be earlier than 31 days in the past")
        }

        val cacheKey = "route:$tenantId:$serviceDate"

        // 1. Try cache
        val cachedJson: String? = try {
            redisTemplate?.opsForValue()?.get(cacheKey)
        } catch (e: Exception) {
            logger.debug("Redis cache get failed, using local cache: {}", e.message)
            null
        } ?: localRouteCache[cacheKey]

        if (cachedJson != null) {
            val response = objectMapper.readValue(cachedJson, RouteResponse::class.java)
            val etag = generateEtag(cachedJson)
            return Pair(response, etag)
        }

        // 2. Materialize route with single-flight stampede lock (§5)
        val lockKey = "lock:$cacheKey"
        val acquired = try {
            redisTemplate?.opsForValue()?.setIfAbsent(lockKey, "1", 30, TimeUnit.SECONDS) ?: true
        } catch (e: Exception) {
            true
        }

        return try {
            val response = materializeRoute(tenantId, serviceDate)
            val json = objectMapper.writeValueAsString(response)

            // Cache TTL: expire at 14:00 IST of service_date (§5)
            val expiryInstant = serviceDate.atTime(14, 0).atZone(istZone).toInstant()
            val nowInstant = clock.instant()
            val ttlSeconds = if (expiryInstant.isAfter(nowInstant)) {
                Duration.between(nowInstant, expiryInstant).seconds
            } else {
                3600L // 1 hour if already past 14:00 IST
            }

            localRouteCache[cacheKey] = json
            try {
                redisTemplate?.opsForValue()?.set(cacheKey, json, ttlSeconds, TimeUnit.SECONDS)
            } catch (e: Exception) {
                logger.debug("Failed to set Redis route cache: {}", e.message)
            }

            val etag = generateEtag(json)
            Pair(response, etag)
        } finally {
            if (acquired) {
                try {
                    redisTemplate?.delete(lockKey)
                } catch (e: Exception) {
                    // ignore
                }
            }
        }
    }

    private fun materializeRoute(tenantId: UUID, serviceDate: LocalDate): RouteResponse {
        val debtors = debtorRepository.findAllByTenantIdOrderByRouteSeqAscNameAsc(tenantId)
        val memberships = membershipRepository.findAllByTenantId(tenantId).associateBy { it.id }
        val catalogItems = itemRepository.findAllByTenantId(tenantId)
        val debtorItems = debtorItemRepository.findAllByTenantId(tenantId).associateBy { Pair(it.debtorId, it.itemId) }
        val activeSkips = skipWindowRepository.findAllActiveSkipsForDate(tenantId, serviceDate).associateBy { it.debtorId }
        val intents = intentRepository.findAllByTenantIdAndServiceDate(tenantId, serviceDate).associateBy { Pair(it.debtorId, it.itemId) }
        val liveEntries = ledgerEntryRepository.findLiveByTenantAndDate(tenantId, serviceDate).associateBy { Pair(it.debtorId, it.itemId) }

        val stops = mutableListOf<RouteStopDto>()
        var recordedDoors = 0
        var skipDoors = 0

        for (debtor in debtors) {
            val skip = activeSkips[debtor.id]
            val hasSkip = skip != null
            if (hasSkip) skipDoors++

            val itemsForStop = mutableListOf<RouteStopItemDto>()

            for (item in catalogItems) {
                val debtorItem = debtorItems[Pair(debtor.id, item.id)]
                val standingDefault = debtorItem?.defaultQtyMilli ?: 0L
                val intent = intents[Pair(debtor.id, item.id)]

                val onRoute = item.alwaysOnRoute || standingDefault > 0L || intent != null
                if (!onRoute) continue

                val (suggestedQty, flag) = when {
                    hasSkip -> Pair(0L, "SKIP")
                    intent != null -> Pair(intent.qtyMilli, "INTENT")
                    else -> Pair(standingDefault, "DEFAULT")
                }

                val ratePaise = debtorItem?.ratePaise ?: item.defaultRatePaise
                val liveEntry = liveEntries[Pair(debtor.id, item.id)]

                itemsForStop.add(
                    RouteStopItemDto(
                        item_id = item.id,
                        name = item.name,
                        sku = item.sku,
                        unit_code = item.unitCode,
                        step_milli = item.stepMilli,
                        max_qty_milli = item.maxQtyMilli,
                        rate_paise = ratePaise,
                        suggested_qty_milli = suggestedQty,
                        flag = flag,
                        actual_entry_id = liveEntry?.id,
                        actual_qty_milli = liveEntry?.qtyMilli,
                        actual_amount_paise = liveEntry?.amountPaise,
                        confirm_state = liveEntry?.confirmState
                    )
                )
            }

            val phone = memberships[debtor.primaryMembershipId]?.phone
            val isRecorded = itemsForStop.any { it.actual_entry_id != null }
            if (isRecorded) recordedDoors++

            stops.add(
                RouteStopDto(
                    debtor_id = debtor.id,
                    name = debtor.name,
                    route_seq = debtor.routeSeq,
                    phone = phone,
                    address = debtor.address,
                    notes = debtor.notes,
                    is_skipped = hasSkip,
                    skip_note = skip?.note,
                    items = itemsForStop
                )
            )
        }

        val totalDoors = stops.size
        val pendingDoors = maxOf(0, totalDoors - recordedDoors - skipDoors)

        return RouteResponse(
            service_date = serviceDate,
            stops = stops,
            total_doors = totalDoors,
            recorded_doors = recordedDoors,
            pending_doors = pendingDoors,
            skip_doors = skipDoors
        )
    }

    fun invalidateRouteCache(tenantId: UUID, serviceDate: LocalDate) {
        val cacheKey = "route:$tenantId:$serviceDate"
        localRouteCache.remove(cacheKey)
        try {
            redisTemplate?.delete(cacheKey)
            logger.debug("Invalidated route cache for {}", cacheKey)
        } catch (e: Exception) {
            logger.warn("Failed to delete Redis route cache key {}: {}", cacheKey, e.message)
        }
    }

    private fun generateEtag(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hashBytes = digest.digest(content.toByteArray(Charsets.UTF_8))
        val hex = hashBytes.joinToString("") { "%02x".format(it) }
        return "\"$hex\""
    }
}

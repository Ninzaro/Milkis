package `in`.saajhakhata.api.controller

import java.time.Instant
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

data class HealthResponse(
    val status: String,
    val service: String,
    val version: String,
    val timestamp: Instant
)

@RestController
class HealthController {

    @GetMapping("/health")
    fun health(): ResponseEntity<HealthResponse> {
        return ResponseEntity.ok(
            HealthResponse(
                status = "UP",
                service = "saajhakhata-api",
                version = "0.1.0",
                timestamp = Instant.now()
            )
        )
    }
}

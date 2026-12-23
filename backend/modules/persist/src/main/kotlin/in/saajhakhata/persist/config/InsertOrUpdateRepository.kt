package `in`.saajhakhata.persist.config

import org.springframework.data.jdbc.core.JdbcAggregateOperations
import org.springframework.data.jdbc.core.convert.JdbcConverter
import org.springframework.data.jdbc.repository.support.SimpleJdbcRepository
import org.springframework.data.mapping.PersistentEntity
import org.springframework.transaction.annotation.Transactional

/**
 * Every entity gets its UUIDv7 before it is saved. Spring Data JDBC takes a preset id to mean
 * "already stored" and runs an UPDATE, which fails for new rows. So look first, then insert or update.
 */
class InsertOrUpdateRepository<T : Any, ID : Any>(
    private val operations: JdbcAggregateOperations,
    private val entity: PersistentEntity<T, *>,
    converter: JdbcConverter
) : SimpleJdbcRepository<T, ID>(operations, entity, converter) {

    @Transactional
    override fun <S : T> save(instance: S): S {
        val id = entity.getIdentifierAccessor(instance).requiredIdentifier
        return if (operations.existsById(id, instance.javaClass)) operations.update(instance) else operations.insert(instance)
    }
}

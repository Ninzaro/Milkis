package `in`.saajhakhata.persist.config

import java.sql.Array
import org.postgresql.util.PGobject
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.context.annotation.Configuration
import org.springframework.core.convert.converter.Converter
import org.springframework.data.convert.ReadingConverter
import org.springframework.data.convert.WritingConverter
import org.springframework.data.jdbc.repository.config.AbstractJdbcConfiguration
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories
import org.springframework.data.relational.core.dialect.Dialect
import org.springframework.data.relational.core.dialect.PostgresDialect
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations

@ReadingConverter
object PgArrayToListConverter : Converter<Array, List<String>> {
    override fun convert(source: Array): List<String> {
        val raw = source.array
        return when (raw) {
            is kotlin.Array<*> -> raw.filterIsInstance<String>()
            is Collection<*> -> raw.filterIsInstance<String>()
            else -> emptyList()
        }
    }
}

@WritingConverter
object ListToPgArrayConverter : Converter<List<String>, kotlin.Array<String>> {
    override fun convert(source: List<String>): kotlin.Array<String> {
        return source.toTypedArray()
    }
}

@ReadingConverter
object PgJsonToStringConverter : Converter<PGobject, String> {
    override fun convert(source: PGobject): String? = source.value
}

@Configuration
@EnableJdbcRepositories(
    basePackages = ["in.saajhakhata.persist.repository"],
    repositoryBaseClass = InsertOrUpdateRepository::class
)
class PersistJdbcConfig : AbstractJdbcConfiguration() {
    override fun jdbcDialect(operations: NamedParameterJdbcOperations): Dialect = PostgresDialect.INSTANCE

    override fun userConverters(): List<Any> = listOf(
        PgArrayToListConverter,
        ListToPgArrayConverter,
        PgJsonToStringConverter
    )
}


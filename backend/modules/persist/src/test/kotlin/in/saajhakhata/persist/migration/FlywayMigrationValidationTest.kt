package `in`.saajhakhata.persist.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.core.io.ClassPathResource

class FlywayMigrationValidationTest {

    @Test
    fun `migration V001__init sql exists on classpath and satisfies domain invariants`() {
        val resource = ClassPathResource("db/migration/V001__init.sql")
        assertThat(resource.exists()).isTrue()

        val sql = resource.inputStream.bufferedReader().use { it.readText() }

        // Invariant 1: Multi-tenant partitioning and keys
        assertThat(sql).contains("CREATE TABLE ledger_entry (")
        assertThat(sql).contains("PARTITION BY RANGE (service_date)")
        assertThat(sql).contains("CREATE TABLE ledger_entry_default PARTITION OF ledger_entry DEFAULT")

        // Invariant 2: Single live entry per (tenant_id, debtor_id, item_id, service_date)
        assertThat(sql).contains("CREATE UNIQUE INDEX ledger_entry_one_live")
        assertThat(sql).contains("WHERE confirm_state NOT IN ('VOIDED', 'SUPERSEDED')")

        // Invariant 3: Unpartitioned global mutation_ack idempotency table (K7)
        assertThat(sql).contains("CREATE TABLE mutation_ack (")
        assertThat(sql).contains("PRIMARY KEY (tenant_id, client_uuid)")

        // Invariant 4: Pull event log (K18, §11)
        assertThat(sql).contains("CREATE TABLE sync_event (")
        assertThat(sql).contains("PRIMARY KEY (tenant_id, rev)")

        // Invariant 5: Debtor has NO phone column (K6)
        val debtorDdl = sql.substringAfter("CREATE TABLE debtor (").substringBefore(");")
        assertThat(debtorDdl).contains("primary_membership_id UUID NOT NULL")
        assertThat(debtorDdl).doesNotContain("phone TEXT")

        // Invariant 6: Money and quantity limits (K10)
        assertThat(sql).contains("qty_milli         BIGINT NOT NULL CHECK (qty_milli >= 0 AND qty_milli <= 1000000000)")
        assertThat(sql).contains("rate_paise        BIGINT NOT NULL CHECK (rate_paise > 0)")
        assertThat(sql).contains("amount_paise      BIGINT NOT NULL CHECK (amount_paise >= 0)")

        // Invariant 7: Catalog seed data for milk vertical (§10)
        assertThat(sql).contains("INSERT INTO catalog_seed")
        assertThat(sql).contains("'milk'")
        assertThat(sql).contains("'dahi'")
        assertThat(sql).contains("'paneer'")
        assertThat(sql).contains("'pouch_extra'")

        // Invariant 8: Device session table for refresh token rotation (§12)
        assertThat(sql).contains("CREATE TABLE device_session (")
        assertThat(sql).contains("refresh_token_hash  TEXT NOT NULL UNIQUE")
        assertThat(sql).contains("CHECK (status IN ('ACTIVE', 'USED', 'REVOKED'))")
    }

    @Test
    fun `migration V002__user_device_token sql exists and satisfies token routing invariants`() {
        val resource = ClassPathResource("db/migration/V002__user_device_token.sql")
        assertThat(resource.exists()).isTrue()

        val sql = resource.inputStream.bufferedReader().use { it.readText() }
        assertThat(sql).contains("CREATE TABLE user_device_token (")
        assertThat(sql).contains("user_id     UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE")
        assertThat(sql).contains("CONSTRAINT uq_user_device UNIQUE (user_id, device_id)")
    }
}

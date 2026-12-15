package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/**
 * Flyway 迁移校验：用 H2 的 MySQL 模式执行 V1 脚本，确保生产升级脚本本身可执行。
 */
class FlywayMigrationTest {

    private static final String URL =
            "jdbc:h2:mem:oneai_migration;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";

    @Test
    void 初始迁移脚本可在MySQL模式下完整执行() throws Exception {
        Flyway flyway = Flyway.configure()
                .dataSource(URL, "sa", "")
                .locations("classpath:db/migration")
                .load();
        var result = flyway.migrate();
        assertThat(result.migrationsExecuted).isEqualTo(1);

        try (Connection connection = DriverManager.getConnection(URL, "sa", "");
             Statement statement = connection.createStatement();
             ResultSet tables = statement.executeQuery(
                     "select count(*) from information_schema.tables where table_schema = 'public'")) {
            assertThat(tables.next()).isTrue();
            // 全量实体对应的表都应被创建
            assertThat(tables.getInt(1)).isGreaterThanOrEqualTo(25);
        }
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("1");
    }
}

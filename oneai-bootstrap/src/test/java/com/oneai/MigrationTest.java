package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.ResultSet;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * Flyway 基线脚本在 H2(MySQL 模式) 上可执行，防止迁移脚本语法或顺序问题进入生产。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.datasource.url=jdbc:h2:mem:oneai_flyway;MODE=MySQL;DB_CLOSE_DELAY=-1"
})
class MigrationTest {

    @Autowired
    private DataSource dataSource;

    @Test
    void 迁移后关键表存在() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            assertThat(tableExists(connection, "oneai_app")).isTrue();
            assertThat(tableExists(connection, "oneai_chat_log")).isTrue();
            assertThat(tableExists(connection, "oneai_tenant_invite")).isTrue();
            assertThat(tableExists(connection, "oneai_plugin")).isTrue();
            assertThat(tableExists(connection, "oneai_workflow_trigger")).isTrue();
            assertThat(tableExists(connection, "oneai_tenant_quota")).isTrue();
            try (var statement = connection.prepareStatement(
                    "select count(*) from \"flyway_schema_history\"");
                 ResultSet rs = statement.executeQuery()) {
                rs.next();
                assertThat(rs.getInt(1)).isGreaterThanOrEqualTo(1);
            }
        }
    }

    private static boolean tableExists(Connection connection, String table) throws Exception {
        try (var statement = connection.prepareStatement(
                "select count(*) from information_schema.tables where lower(table_name) = ?")) {
            statement.setString(1, table.toLowerCase());
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }
}

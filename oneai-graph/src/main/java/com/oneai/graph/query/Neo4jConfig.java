package com.oneai.graph.query;

import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Config;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Neo4j 装配：仅当 {@code oneai.graph.engine=neo4j} 时创建连接。
 */
@Configuration
@ConditionalOnProperty(name = "oneai.graph.engine", havingValue = "neo4j")
public class Neo4jConfig {

    @Bean(destroyMethod = "close")
    public Driver neo4jDriver(
            @Value("${oneai.graph.neo4j.uri:bolt://localhost:7687}") String uri,
            @Value("${oneai.graph.neo4j.username:neo4j}") String username,
            @Value("${oneai.graph.neo4j.password:neo4j}") String password) {
        return GraphDatabase.driver(uri, AuthTokens.basic(username, password),
                Config.builder()
                        .withConnectionTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                        .build());
    }
}

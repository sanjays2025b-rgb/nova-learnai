package com.capilearnai.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;

import static org.assertj.core.api.Assertions.assertThat;

class FlywayOrderConfigTest {

    @Test
    void flywayWaitsForTheLegacyUpgraderAndKeepsItsOtherDependencies() {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        RootBeanDefinition flyway = new RootBeanDefinition(Object.class);
        flyway.setDependsOn("dataSource");
        factory.registerBeanDefinition(FlywayOrderConfig.FLYWAY_BEAN, flyway);

        FlywayOrderConfig.addDependency(factory);
        FlywayOrderConfig.addDependency(factory); // idempotent

        assertThat(factory.getBeanDefinition("flyway").getDependsOn())
                .containsExactly("dataSource", LegacySchemaUpgrader.BEAN_NAME);
    }

    @Test
    void doesNothingWithoutFlyway() {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        FlywayOrderConfig.addDependency(factory);
        assertThat(factory.getBeanDefinitionNames()).isEmpty();
    }

    @Test
    void baselineScriptIsOnTheClasspathAndHasNoVersionTable() throws Exception {
        try (var in = getClass().getClassLoader().getResourceAsStream(LegacySchemaUpgrader.BASELINE_SCRIPT)) {
            assertThat(in).isNotNull();
            String sql = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertThat(sql).contains("CREATE TABLE IF NOT EXISTS users").contains("conversation_id")
                    .doesNotContain("schema_version (");
        }
    }
}

package com.capilearnai.config;

import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Makes Flyway wait for {@link LegacySchemaUpgrader}, so a database created before Flyway is brought to the
 * baseline version before Flyway inspects it. Spring Boot's Flyway auto-configuration registers its
 * {@code Flyway} bean as "flyway"; the migration runs when that bean is initialised, and JPA waits for it.
 */
@Configuration(proxyBeanMethods = false)
public class FlywayOrderConfig {

    static final String FLYWAY_BEAN = "flyway";

    @Bean
    static BeanFactoryPostProcessor flywayAfterLegacyUpgrade() {
        return FlywayOrderConfig::addDependency;
    }

    static void addDependency(ConfigurableListableBeanFactory beanFactory) {
        if (!beanFactory.containsBeanDefinition(FLYWAY_BEAN)) {
            return;
        }
        BeanDefinition flyway = beanFactory.getBeanDefinition(FLYWAY_BEAN);
        List<String> dependsOn = new ArrayList<>();
        if (flyway.getDependsOn() != null) {
            dependsOn.addAll(Arrays.asList(flyway.getDependsOn()));
        }
        if (!dependsOn.contains(LegacySchemaUpgrader.BEAN_NAME)) {
            dependsOn.add(LegacySchemaUpgrader.BEAN_NAME);
        }
        flyway.setDependsOn(dependsOn.toArray(String[]::new));
    }
}

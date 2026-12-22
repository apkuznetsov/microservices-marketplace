package kuznetsov.marketplace.settings.autoconfig;

import jakarta.annotation.Priority;
import liquibase.integration.spring.SpringLiquibase;
import lombok.SneakyThrows;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;

import javax.sql.DataSource;

@Configuration(proxyBeanMethods = false)
@AutoConfigureAfter(DataJpaRepositoriesAutoConfiguration.class)
@Import(SettingEntityRegistrar.class)
public class SettingAutoconfig {

    private static final String CHANGES_LOG = "classpath:db.changelog/db.changelog-settings-starter.xml";

    @Bean
    @Priority(Ordered.LOWEST_PRECEDENCE)
    @SneakyThrows
    public SpringLiquibase springLiquibaseSetting(DataSource dataSource) {
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setLiquibaseSchema(dataSource.getConnection().getSchema());
        liquibase.setChangeLog(CHANGES_LOG);

        return liquibase;
    }

}

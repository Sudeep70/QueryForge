package dev.queryforge.service;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Seed a new hosted database once. Local Compose initializes its own database,
 * so this path is disabled unless explicitly enabled by the hosted service.
 */
@Component
public class HostedDemoInitializer implements InitializingBean {
    private final DataSource dataSource;
    private final boolean seedOnStartup;

    public HostedDemoInitializer(DataSource dataSource,
                                 @Value("${queryforge.seed-on-startup:false}") boolean seedOnStartup) {
        this.dataSource = dataSource;
        this.seedOnStartup = seedOnStartup;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        if (!seedOnStartup) {
            return;
        }

        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // Both schema creation and the inserts commit together. An interrupted
                // first deployment can safely retry without leaving half the dataset.
                try (Statement statement = connection.createStatement();
                     ResultSet result = statement.executeQuery(
                             "SELECT to_regclass('public.customers') IS NOT NULL")) {
                    if (result.next() && result.getBoolean(1)) {
                        connection.rollback();
                        return;
                    }
                }
                ScriptUtils.executeSqlScript(connection,
                        new ClassPathResource("demo/001-schema-and-seed.sql"));
                connection.commit();
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
    }
}

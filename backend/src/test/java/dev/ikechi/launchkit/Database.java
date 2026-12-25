package dev.ikechi.launchkit;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/** A real Postgres, used as the ordinary user that production has. */
@TestConfiguration(proxyBeanMethods = false)
public class Database {

	@Bean
	PostgreSQLContainer postgres() {
		return new PostgreSQLContainer("postgres:16-alpine")
			.withCopyFileToContainer(MountableFile.forClasspathResource("ordinary-user.sql"),
					"/docker-entrypoint-initdb.d/ordinary-user.sql");
	}

	@Bean
	DynamicPropertyRegistrar connection(PostgreSQLContainer postgres) {
		return registry -> {
			registry.add("spring.datasource.url", () -> "jdbc:postgresql://" + postgres.getHost() + ":"
					+ postgres.getMappedPort(5432) + "/launchkit");
			registry.add("spring.datasource.username", () -> "launchkit");
			registry.add("spring.datasource.password", () -> "launchkit");
		};
	}

}

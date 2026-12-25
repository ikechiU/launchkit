package dev.ikechi.launchkit;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.NestedExceptionUtils;
import org.testcontainers.postgresql.PostgreSQLContainer;

class SafeDatabaseUserTests {

	@Test
	void refusesToStartAsASuperuser() {
		try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")) {
			postgres.start();
			Exception refused = assertThrows(Exception.class,
					() -> SpringApplication.run(LaunchKitApplication.class, "--server.port=0",
							"--spring.datasource.url=" + postgres.getJdbcUrl(),
							"--spring.datasource.username=" + postgres.getUsername(),
							"--spring.datasource.password=" + postgres.getPassword()));
			assertTrue(NestedExceptionUtils.getMostSpecificCause(refused).getMessage().contains("superuser"));
		}
	}

}

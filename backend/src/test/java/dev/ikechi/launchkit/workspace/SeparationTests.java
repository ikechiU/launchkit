package dev.ikechi.launchkit.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.ApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/** One company trying to reach another's data. */
class SeparationTests extends ApiTest {

	@Autowired
	JdbcClient db;

	@Autowired
	TransactionTemplate transaction;

	@Autowired
	WorkspaceAccess access;

	Person ana;

	Person ben;

	String anas;

	String bens;

	String bensProject;

	@BeforeEach
	void twoCompanies() throws Exception {
		ana = person("Ana");
		ben = person("Ben");
		anas = workspace(ana, "Ana's company");
		bens = workspace(ben, "Ben's company");
		project(ana, anas, "Ana's plan");
		bensProject = project(ben, bens, "Ben's secret");
	}

	@Test
	void everyWayInIsClosedToOutsiders() throws Exception {
		String name = "{\"name\": \"Taken over\"}";
		List<MockHttpServletRequestBuilder> attempts = List.of(get("/api/v1/workspaces/{w}/members", bens),
				get("/api/v1/workspaces/{w}/projects", bens), delete("/api/v1/workspaces/{w}", bens),
				delete("/api/v1/workspaces/{w}/members/{m}", bens, ben.id()),
				delete("/api/v1/workspaces/{w}/members/{m}", bens, ana.id()),
				delete("/api/v1/workspaces/{w}/projects/{p}", bens, bensProject));
		for (MockHttpServletRequestBuilder attempt : attempts) {
			call(ana, attempt).andExpect(status().isNotFound());
		}
		call(ana, patch("/api/v1/workspaces/{w}", bens), name).andExpect(status().isNotFound());
		call(ana, post("/api/v1/workspaces/{w}/projects", bens), name).andExpect(status().isNotFound());
		call(ana, patch("/api/v1/workspaces/{w}/projects/{p}", bens, bensProject), name).andExpect(status().isNotFound());
		call(ana, patch("/api/v1/workspaces/{w}/members/{m}", bens, ana.id()), "{\"role\": \"OWNER\"}")
			.andExpect(status().isNotFound());

		call(ben, get("/api/v1/workspaces")).andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].name").value("Ben's company"));
	}

	@Test
	void anotherCompanysProjectCannotBeReachedThroughYourOwnWorkspace() throws Exception {
		call(ana, delete("/api/v1/workspaces/{w}/projects/{p}", anas, bensProject)).andExpect(status().isNotFound());
		call(ana, patch("/api/v1/workspaces/{w}/projects/{p}", anas, bensProject), "{\"name\": \"Mine\"}")
			.andExpect(status().isNotFound());
		call(ben, get("/api/v1/workspaces/{w}/projects", bens)).andExpect(jsonPath("$[0].name").value("Ben's secret"));
	}

	@Test
	void aMissingWorkspaceLooksTheSameAsSomeoneElses() throws Exception {
		String theirs = read(call(ana, get("/api/v1/workspaces/{w}/projects", bens)), "$.detail");
		String missing = read(call(ana, get("/api/v1/workspaces/{w}/projects", UUID.randomUUID())), "$.detail");
		assertEquals(missing, theirs);
	}

	@Test
	void aQueryThatForgetsItsFilterStillSeesOneWorkspace() {
		List<String> names = transaction.execute(tx -> {
			access.enter(ana.id(), UUID.fromString(anas), Role.MEMBER);
			return db.sql("SELECT name FROM projects").query(String.class).list();
		});
		assertEquals(List.of("Ana's plan"), names);
		int changed = transaction.execute(tx -> {
			access.enter(ana.id(), UUID.fromString(anas), Role.MEMBER);
			return db.sql("UPDATE projects SET name = 'x' WHERE id = :id").param("id", UUID.fromString(bensProject)).update();
		});
		assertEquals(0, changed);
	}

	@Test
	void nothingIsVisibleBeforeAWorkspaceIsChosen() {
		for (String table : List.of("workspaces", "memberships", "projects")) {
			assertEquals(0, db.sql("SELECT count(*) FROM " + table).query(Integer.class).single(), table);
		}
	}

	@Test
	void rowsCannotBePutInAnotherWorkspace() {
		assertThrows(DataAccessException.class, () -> transaction.executeWithoutResult(tx -> {
			access.enter(ana.id(), UUID.fromString(anas), Role.MEMBER);
			db.sql("INSERT INTO projects (id, workspace_id, name) VALUES (gen_random_uuid(), :w, 'Planted')")
				.param("w", UUID.fromString(bens)).update();
		}));
		assertThrows(DataAccessException.class, () -> transaction.executeWithoutResult(tx -> {
			access.identify(ana.id());
			db.sql("INSERT INTO memberships (workspace_id, user_id, role) VALUES (:w, :u, 'OWNER')")
				.param("w", UUID.fromString(bens)).param("u", ana.id()).update();
		}));
	}

	/** Fails when a later migration adds a table for workspaces and forgets the rules. */
	@Test
	void everyTableAWorkspaceOwnsIsProtected() {
		List<String> unprotected = db.sql("""
				SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
				WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p')
				AND (c.relname = 'workspaces' OR EXISTS (SELECT 1 FROM pg_attribute a
				     WHERE a.attrelid = c.oid AND a.attname = 'workspace_id' AND NOT a.attisdropped))
				AND NOT (c.relrowsecurity AND c.relforcerowsecurity
				     AND EXISTS (SELECT 1 FROM pg_policy p WHERE p.polrelid = c.oid))""").query(String.class).list();
		assertEquals(List.of(), unprotected);
	}

	@Test
	void accessOutsideATransactionIsRefused() {
		assertThrows(IllegalStateException.class, () -> access.enter(ana.id(), UUID.fromString(anas), Role.MEMBER));
	}

}

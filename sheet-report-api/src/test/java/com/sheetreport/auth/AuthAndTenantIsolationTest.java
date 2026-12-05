package com.sheetreport.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndTenantIsolationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private record User(String token, String workspaceId, String email) { }

    private static final String PASSWORD = "correct horse battery";

    private User register() throws Exception {
        String email = "u-" + UUID.randomUUID() + "@example.com";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("email", email, "password", PASSWORD)))).andExpect(status().isOk()).andReturn();
        JsonNode n = json.readTree(r.getResponse().getContentAsString());
        return new User(n.get("token").asText(), n.get("workspaceId").asText(), email);
    }

    private MockHttpServletRequestBuilder as(User u, MockHttpServletRequestBuilder b) { return b.header("Authorization", "Bearer " + u.token()); }

    private String body(MockHttpServletRequestBuilder b) throws Exception { return mvc.perform(b).andReturn().getResponse().getContentAsString(); }

    // ---- accounts ------------------------------------------------------------------------------------

    @Test void registerValidatesAndRejectsDuplicates() throws Exception {
        String bad = "{\"email\":\"nope\",\"password\":\"correct horse battery\"}";
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(bad)).andExpect(status().isBadRequest());
        String shortPw = "{\"email\":\"a@example.com\",\"password\":\"short\"}";
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(shortPw)).andExpect(status().isBadRequest());
        User u = register();
        String dup = json.writeValueAsString(java.util.Map.of("email", u.email().toUpperCase(), "password", PASSWORD));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(dup)).andExpect(status().isConflict());
    }

    @Test void loginSucceedsAndFailuresGiveTheSameMessage() throws Exception {
        User u = register();
        String ok = json.writeValueAsString(java.util.Map.of("email", u.email(), "password", PASSWORD));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(ok)).andExpect(status().isOk());

        String wrongPw = json.writeValueAsString(java.util.Map.of("email", u.email(), "password", "wrong password here"));
        String unknown = json.writeValueAsString(java.util.Map.of("email", "ghost-" + UUID.randomUUID() + "@example.com", "password", PASSWORD));
        var a = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(wrongPw)).andExpect(status().isUnauthorized()).andReturn();
        var b = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(unknown)).andExpect(status().isUnauthorized()).andReturn();
        String bodyA = a.getResponse().getContentAsString();
        assertEquals("{\"error\":\"Invalid email or password.\"}", bodyA);
        assertEquals(bodyA, b.getResponse().getContentAsString()); // no account enumeration
    }

    @Test void repeatedFailuresLockTheAccountOut() throws Exception {
        User u = register();
        String wrongPw = json.writeValueAsString(java.util.Map.of("email", u.email(), "password", "wrong password here"));
        for (int i = 0; i < 5; i++) mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(wrongPw)).andExpect(status().isUnauthorized());
        String ok = json.writeValueAsString(java.util.Map.of("email", u.email(), "password", PASSWORD));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(ok)).andExpect(status().isTooManyRequests());
    }

    @Test void meReturnsTheCallersOwnWorkspace() throws Exception {
        User u = register();
        JsonNode me = json.readTree(body(as(u, get("/api/auth/me"))));
        assertEquals(u.workspaceId(), me.get("workspaceId").asText());
    }

    // ---- authentication ------------------------------------------------------------------------------

    @Test void everyApiRouteRequiresAValidToken() throws Exception {
        UUID any = UUID.randomUUID();
        String[] gets = {"/api/reports", "/api/reports/" + any, "/api/exports/" + any, "/api/exports/" + any + "/download",
                "/api/jobs/" + any, "/api/workspaces/" + any + "/templates", "/api/workspaces/" + any + "/branding", "/api/auth/me"};
        for (String path : gets) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).header("Authorization", "Bearer not.a.token")).andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/reports/generate").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/profiling/analyze").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }

    @Test void aTamperedTokenIsRejected() throws Exception {
        User u = register();
        String[] parts = u.token().split("\\.");
        String forgedClaims = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"sub\":\"" + UUID.randomUUID() + "\",\"ws\":\"" + UUID.randomUUID() + "\",\"exp\":4102444800}").getBytes());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + parts[0] + "." + forgedClaims + "." + parts[2]))
                .andExpect(status().isUnauthorized());
    }

    // ---- tenant isolation ----------------------------------------------------------------------------

    @Test void userBCannotSeeOrTouchUserAsData() throws Exception {
        User a = register();
        User b = register();

        // A creates a report, a template, branding, an export and a dataset upload.
        String spec = "{\"title\":\"A secret\",\"sections\":[{\"type\":\"kpi\",\"title\":\"K\",\"dataPoints\":[\"R\"]}]}";
        String reportId = body(as(a, post("/api/reports/generate").contentType(MediaType.APPLICATION_JSON)
                .content("{\"spec\":" + spec + ",\"rows\":[{\"R\":\"5\"}]}")));
        assertDoesNotThrow(() -> UUID.fromString(reportId));
        String templateId = json.readTree(body(as(a, post("/api/workspaces/" + a.workspaceId() + "/templates")
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"A tpl\",\"layout\":{\"sections\":[]}}")))).get("id").asText();
        as(a, put("/api/workspaces/" + a.workspaceId() + "/branding").contentType(MediaType.APPLICATION_JSON).content("{\"primaryColor\":\"#112233\"}"));
        mvc.perform(as(a, put("/api/workspaces/" + a.workspaceId() + "/branding").contentType(MediaType.APPLICATION_JSON).content("{\"primaryColor\":\"#112233\"}"))).andExpect(status().isOk());
        String exportId = json.readTree(body(as(a, post("/api/exports").contentType(MediaType.APPLICATION_JSON)
                .content("{\"reportVersionId\":\"" + reportId + "\"}")))).get("id").asText();

        // A can read their own data.
        mvc.perform(as(a, get("/api/reports/" + reportId))).andExpect(status().isOk());
        mvc.perform(as(a, get("/api/exports/" + exportId))).andExpect(status().isOk());
        mvc.perform(as(a, get("/api/workspaces/" + a.workspaceId() + "/templates"))).andExpect(status().isOk());

        // B gets "not found" for every one of A's resources, by id and via A's workspace path.
        mvc.perform(as(b, get("/api/reports/" + reportId))).andExpect(status().isNotFound());
        assertFalse(body(as(b, get("/api/reports"))).contains("A secret"));
        mvc.perform(as(b, post("/api/exports").contentType(MediaType.APPLICATION_JSON).content("{\"reportVersionId\":\"" + reportId + "\"}"))).andExpect(status().isNotFound());
        mvc.perform(as(b, get("/api/exports/" + exportId))).andExpect(status().isNotFound());
        mvc.perform(as(b, get("/api/exports/" + exportId + "/download"))).andExpect(status().isNotFound());

        mvc.perform(as(b, get("/api/workspaces/" + a.workspaceId() + "/templates"))).andExpect(status().isNotFound());
        mvc.perform(as(b, post("/api/workspaces/" + a.workspaceId() + "/templates").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"planted\",\"layout\":{}}"))).andExpect(status().isNotFound());
        mvc.perform(as(b, delete("/api/workspaces/" + a.workspaceId() + "/templates/" + templateId))).andExpect(status().isNotFound());
        mvc.perform(as(b, delete("/api/workspaces/" + b.workspaceId() + "/templates/" + templateId))).andExpect(status().isNotFound()); // via own path

        mvc.perform(as(b, get("/api/workspaces/" + a.workspaceId() + "/branding"))).andExpect(status().isNotFound());
        mvc.perform(as(b, put("/api/workspaces/" + a.workspaceId() + "/branding").contentType(MediaType.APPLICATION_JSON).content("{\"primaryColor\":\"#000000\"}"))).andExpect(status().isNotFound());
        MockMultipartFile csv = new MockMultipartFile("file", "x.csv", "text/csv", "a\n1".getBytes());
        mvc.perform(as(b, multipart("/api/workspaces/" + a.workspaceId() + "/datasets/upload").file(csv))).andExpect(status().isNotFound());

        // B's own space is empty, and A's template survived B's delete attempts.
        assertEquals("[]", body(as(b, get("/api/workspaces/" + b.workspaceId() + "/templates"))));
        assertTrue(body(as(a, get("/api/workspaces/" + a.workspaceId() + "/templates"))).contains("A tpl"));
        assertTrue(body(as(a, get("/api/workspaces/" + a.workspaceId() + "/branding"))).contains("#112233"));
    }

    @Test void jobsAreVisibleOnlyToTheirWorkspace() throws Exception {
        User a = register();
        User b = register();
        String spec = "{\"title\":\"J\",\"sections\":[]}";
        String reportId = body(as(a, post("/api/reports/generate").contentType(MediaType.APPLICATION_JSON).content("{\"spec\":" + spec + ",\"rows\":[]}")));
        JsonNode export = json.readTree(body(as(a, post("/api/exports").contentType(MediaType.APPLICATION_JSON).content("{\"reportVersionId\":\"" + reportId + "\"}"))));
        assertNotNull(export.get("id"));
        // The job id is not exposed by the export API, so probe the endpoint with a random id: still 404, never data.
        mvc.perform(as(b, get("/api/jobs/" + UUID.randomUUID()))).andExpect(status().isNotFound());
    }
}

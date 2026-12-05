package com.sheetreport.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sheetreport.branding.BrandingConfig;
import com.sheetreport.branding.BrandingValidator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MetricFormatAndBrandingTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private static String png(int size) {
        byte[] b = new byte[size];
        b[0] = (byte) 0x89; b[1] = 'P'; b[2] = 'N'; b[3] = 'G';
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(b);
    }

    // ---- display formatting ----------------------------------------------------------------------------

    @Test void formatsMoneyPercentAndPlainNumbersTheUsWay() {
        assertEquals("$845,000", MetricFormat.format(new BigDecimal("845000"), "USD"));
        assertEquals("$1,234.50", MetricFormat.format(new BigDecimal("1234.50"), "USD"));
        assertEquals("$84,882.50", MetricFormat.format(new BigDecimal("84882.5"), "USD"));
        assertEquals("$81,348", MetricFormat.format(new BigDecimal("81348.00"), "USD"));
        assertEquals("$47,833.80", MetricFormat.format(new BigDecimal("47833.8"), "USD"));
        assertEquals("-$31,889.20", MetricFormat.format(new BigDecimal("-31889.2"), "USD"));
        assertEquals("\u20b92,865,278", MetricFormat.format(new BigDecimal("2865278"), "INR"));
        assertEquals("$1,000", MetricFormat.format(new BigDecimal("999.999"), "USD"));
        assertEquals("1,234.5", MetricFormat.format(new BigDecimal("1234.50"), ""));
        assertEquals("-$500", MetricFormat.format(new BigDecimal("-500"), "USD"));
        assertEquals("47.34%", MetricFormat.format(new BigDecimal("47.34"), "%"));
        assertEquals("1,200", MetricFormat.format(new BigDecimal("1200"), ""));
        assertEquals("12 units", MetricFormat.format(new BigDecimal("12"), "units"));
        assertEquals("n/a", MetricFormat.format(null, "USD"));
        assertTrue(MetricFormat.format(new BigDecimal("1000"), "INR").endsWith("1,000")); // symbol or code, never wrong digits
        assertEquals("1,000 ZZZ", MetricFormat.format(new BigDecimal("1000"), "ZZZ")); // not a currency: shown as a unit
    }

    // ---- validation ------------------------------------------------------------------------------------

    @Test void acceptsSmallPngAndJpegOnly() {
        assertTrue(BrandingValidator.isValidLogo(png(100)));
        byte[] jpg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0, 1, 2, 3, 4, 5};
        assertTrue(BrandingValidator.isValidLogo("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpg)));
        assertFalse(BrandingValidator.isValidLogo(null));
        assertFalse(BrandingValidator.isValidLogo("https://example.com/logo.png"));
        assertFalse(BrandingValidator.isValidLogo("data:image/svg+xml;base64," + Base64.getEncoder().encodeToString("<svg onload=alert(1)/>".getBytes())));
        assertFalse(BrandingValidator.isValidLogo("data:image/png;base64," + Base64.getEncoder().encodeToString("not really a png".getBytes()))); // wrong magic bytes
        assertFalse(BrandingValidator.isValidLogo("data:image/png;base64,@@@@"));
        assertFalse(BrandingValidator.isValidLogo(png(400_000))); // over the size cap
    }

    @Test void colorsAndFontsAreStrict() {
        assertTrue(BrandingValidator.isValidColor("#2A56E8"));
        assertFalse(BrandingValidator.isValidColor("red"));
        assertFalse(BrandingValidator.isValidColor("#fff;}</style><script>"));
        assertTrue(BrandingValidator.isValidFont("Georgia, serif"));
        assertFalse(BrandingValidator.isValidFont("x;}</style><script>alert(1)</script>"));
    }

    // ---- the PDF page ------------------------------------------------------------------------------------

    @Test void logoIsEmbeddedOnlyWhenValid() {
        ReportService svc = new ReportService();
        String good = png(64);
        ReportSpecification ok = ReportSpecification.builder().title("T").sections(List.of())
                .branding(BrandingConfig.builder().logoUrl(good).primaryColor("#7b2d8e").build()).build();
        String html = svc.toHtml(ok);
        assertTrue(html.contains("<img alt=\"\" src=\"" + good), "valid logo is embedded");
        assertTrue(html.contains("#7b2d8e"));

        ReportSpecification evil = ReportSpecification.builder().title("T").sections(List.of())
                .branding(BrandingConfig.builder().logoUrl("https://tracker.example/x.png\" onerror=\"alert(1)").primaryColor("red;}</style>").build()).build();
        String safe = svc.toHtml(evil);
        assertFalse(safe.contains("tracker.example"));
        assertFalse(safe.contains("onerror"));
        assertFalse(safe.contains("</style>red"));
    }

    @Test void kpiShowsFormattedMoneyInThePdf() {
        ReportSpecification.Section kpi = ReportSpecification.Section.builder().type("kpi").title("K")
                .metrics(List.of(com.sheetreport.analytics.MetricResult.builder().name("Total Revenue").value(new BigDecimal("845000")).unit("USD").build(),
                        com.sheetreport.analytics.MetricResult.builder().name("Margin").value(new BigDecimal("47.34")).unit("%").build())).build();
        String html = new ReportService().toHtml(ReportSpecification.builder().title("T").sections(List.of(kpi)).build());
        assertTrue(html.contains("$845,000"));
        assertTrue(html.contains("47.34%"));
    }

    // ---- the endpoint -----------------------------------------------------------------------------------

    @Test void brandingEndpointRejectsUnsafeValuesAndAcceptsGoodOnes() throws Exception {
        String email = "brand-" + UUID.randomUUID() + "@example.com";
        String reg = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", "correct horse battery")))).andReturn().getResponse().getContentAsString();
        String token = json.readTree(reg).get("token").asText();
        String ws = json.readTree(reg).get("workspaceId").asText();
        String url = "/api/workspaces/" + ws + "/branding";

        for (String bad : new String[]{"{\"primaryColor\":\"red\"}", "{\"logoUrl\":\"https://x.example/a.png\"}", "{\"fontFamily\":\"a;b</style>\"}"}) {
            mvc.perform(put(url).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(bad)).andExpect(status().isBadRequest());
        }
        String good = json.writeValueAsString(Map.of("primaryColor", "#7B2D8E", "fontFamily", "Georgia, serif", "logoUrl", png(200)));
        mvc.perform(put(url).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(good)).andExpect(status().isOk());
    }
}

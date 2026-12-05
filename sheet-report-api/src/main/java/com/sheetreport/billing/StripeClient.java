package com.sheetreport.billing;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

/** Minimal Stripe REST access (form-encoded POST). An interface so tests don't call the network. */
public interface StripeClient {
    JsonNode post(String path, Map<String, String> form);
}

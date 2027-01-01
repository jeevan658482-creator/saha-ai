package org.saha.ai.core;

/** Future AI engines can propose text; only the local command layer may execute actions. */
public interface EngineProvider {
    enum Edition { SELF_HOSTED, MANAGED }
    Edition edition();
    String modelName();
    /** Cannot silently switch to a different provider or transmit data without consent. */
    String respond(String explicitlyApprovedInput) throws Exception;
}

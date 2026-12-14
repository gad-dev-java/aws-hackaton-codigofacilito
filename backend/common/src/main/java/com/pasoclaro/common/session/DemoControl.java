package com.pasoclaro.common.session;
public record DemoControl(boolean enabled,long sessionsCreated,long analysisAttempts,long bedrockInvocations) {
    public DemoControl(boolean enabled,long sessionsCreated){this(enabled,sessionsCreated,0,0);}
}

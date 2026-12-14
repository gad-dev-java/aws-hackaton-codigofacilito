package com.pasoclaro.common.document;
public enum DocumentStatus {
    AWAITING_UPLOAD, QUEUED, ANALYZING, PREPARING_GUIDE, READY, REJECTED, FAILED;
    public boolean terminal() { return this==READY || this==REJECTED || this==FAILED; }
}

package com.pasoclaro.common.document;
import java.time.Instant;
import java.util.UUID;
public record WorkerSlot(String owner,UUID documentId,Instant leaseUntil) {}

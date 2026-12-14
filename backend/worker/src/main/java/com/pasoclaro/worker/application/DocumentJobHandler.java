package com.pasoclaro.worker.application;
import com.amazonaws.services.lambda.runtime.events.S3Event;
@FunctionalInterface
public interface DocumentJobHandler { void process(S3Event event); }

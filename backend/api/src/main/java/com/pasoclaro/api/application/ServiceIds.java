package com.pasoclaro.api.application;

import java.util.UUID;

/** Replaceable source for session identities and export lease owners. */
@FunctionalInterface
public interface ServiceIds {
    UUID next();
}

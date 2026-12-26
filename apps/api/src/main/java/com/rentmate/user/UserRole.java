package com.rentmate.user;

public enum UserRole {
    SEEKER,
    OWNER,
    TENANT,
    BROKER,
    ADMIN,
    DATA_OPS;

    public boolean isPublicSelfAssignable() {
        return this == SEEKER || this == OWNER || this == TENANT || this == BROKER;
    }
}

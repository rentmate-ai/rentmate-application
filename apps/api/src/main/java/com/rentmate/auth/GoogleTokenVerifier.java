package com.rentmate.auth;

public interface GoogleTokenVerifier {

    record GoogleIdentity(String subject, String email, String displayName, String pictureUrl) {}

    GoogleIdentity verifyIdToken(String idToken, String expectedClientId);
}

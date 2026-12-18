package com.example.app.security.helper;

import org.springframework.security.core.userdetails.UserDetails;

/** {@link UserDetails} extension exposing monotonic {@code tokenVersion} for stateless JWT revocation. */
public interface VersionedUserDetails extends UserDetails {

    long tokenVersion();
}

package com.example.app.application.service;

import com.example.app.security.model.request.IdentityRequest;
import com.example.app.security.model.request.LoginRequest;
import com.example.app.security.model.request.PasswordRequest;
import com.example.app.security.model.request.UpdateIdentityRequest;
import com.example.app.security.model.response.IdentityResponse;
import com.example.app.security.model.response.LoginResponse;

public interface IdentityService {

    LoginResponse login(LoginRequest loginRequest);

    IdentityResponse signup(IdentityRequest identityRequest);

    IdentityResponse bootstrapSuperUser(IdentityRequest identityRequest);

    boolean syncBootstrapSuperUser(IdentityRequest identityRequest);

    IdentityResponse getByUserName(String userName);

    IdentityResponse updateAuthenticationDetails(String userName, UpdateIdentityRequest identityRequest);

    void changePassword(PasswordRequest passwordRequest);

    void deactivateAuthentication(String userName);

    void resetPassword(String userName);
}

package com.example.app.application.service;

import com.example.app.security.model.request.AccountRequest;
import com.example.app.security.model.response.AccountResponse;

public interface AccountService {
    AccountResponse createAccount(AccountRequest accountRequest, String username);

    AccountResponse getAccount(String identifier, String username);

    AccountResponse updateAccountDetails(String identifier, AccountRequest accountRequest, String username);

    void deactivateAccount(String identifier, String username);
}

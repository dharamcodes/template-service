package com.example.app.security.model.response;

import lombok.Builder;

@Builder
public record LoginResponse(String userName, String token) {

    @Override
    public String toString() {
        return "LoginResponse[userName=" + userName + "]";
    }
}

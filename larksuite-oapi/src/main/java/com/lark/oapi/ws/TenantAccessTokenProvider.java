package com.lark.oapi.ws;

@FunctionalInterface
public interface TenantAccessTokenProvider {
    /** Returns the current tenant access token without the Bearer prefix. */
    String retrieveToken() throws Exception;
}

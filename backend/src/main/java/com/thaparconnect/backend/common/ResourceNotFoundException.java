package com.thaparconnect.backend.common;

import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends ApiException {
    public ResourceNotFoundException(String resourceName, String fieldName, Object fieldValue) {
        super(HttpStatus.NOT_FOUND, "NOT_FOUND",
                String.format("%s not found with %s: '%s'", resourceName, fieldName, fieldValue));
    }
}
// classic 404 not found
// bs new file bna di
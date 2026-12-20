package com.meditag.server.service;

import com.meditag.server.exception.ApiException;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** 断言业务异常的错误码，避免测试里重复样板。 */
final class ApiExceptionAssert {

    private ApiExceptionAssert() {
    }

    static void assertCode(String code, Runnable action) {
        ApiException ex = assertThrows(ApiException.class, action::run);
        assertEquals(code, ex.getCode());
    }

    static void assertStatus(HttpStatus status, Runnable action) {
        ApiException ex = assertThrows(ApiException.class, action::run);
        assertEquals(status, ex.getStatus());
    }
}

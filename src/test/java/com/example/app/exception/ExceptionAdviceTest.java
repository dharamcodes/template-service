package com.example.app.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.app.exception.constant.ErrorType;
import com.example.app.exception.model.AppErrorModel;
import com.example.app.exception.model.ServerErrorModel;
import jakarta.validation.ConstraintViolationException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

class ExceptionAdviceTest {

    private MessageSource messageSource;
    private ExceptionAdvice advice;

    @BeforeEach
    void setUp() {
        messageSource = mock(MessageSource.class);
        for (ErrorType type : ErrorType.values()) {
            when(messageSource.getMessage(type.getMessage(), null, type.getMessage(), Locale.ENGLISH))
                    .thenReturn("msg:" + type.name());
        }
        advice = new ExceptionAdvice(messageSource);
    }

    @Test
    @DisplayName("Should map ServerException to ServerErrorModel with request URI and UTC Instant")
    void shouldHandleServerException() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/candles");
        ResponseEntity<ServerErrorModel> response =
                advice.handle(new ServerException(ErrorType.INTERNAL_ERROR), request);

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody())
                .isNotNull()
                .satisfies(body -> {
                    assertThat(body.errorCode()).isEqualTo("E0007");
                    assertThat(body.message()).isEqualTo("msg:INTERNAL_ERROR");
                    assertThat(body.uri()).isEqualTo("/api/v1/candles");
                    assertThat(body.timestamp()).isNotNull();
                });
    }

    @Test
    @DisplayName("Should map MissingServletRequestParameterException to 400 E0040")
    void shouldHandleMissingRequestParameter() {
        ResponseEntity<AppErrorModel> response =
                advice.handleMissingParam(new MissingServletRequestParameterException("symbol", "String"));

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().errorCode()).isEqualTo("E0040");
        assertThat(response.getBody().message()).isEqualTo("msg:MISSING_PARAMETER");
    }

    @Test
    @DisplayName("Should map AppException, DuplicateKeyException, upstream RestClient, MVC, and runtime errors")
    void shouldHandleAllMvcUpstreamAndRuntimeExceptions() {
        ResponseEntity<AppErrorModel> appResp = advice.handle(new AppException(ErrorType.DATA_NOT_FOUND));
        assertThat(appResp.getStatusCode().value()).isEqualTo(404);
        assertThat(appResp.getBody().errorCode()).isEqualTo("E0004");

        ResponseEntity<AppErrorModel> accessDeniedResp = advice.handleAccessDenied(new AccessDeniedException("denied"));
        assertThat(accessDeniedResp.getStatusCode().value()).isEqualTo(403);
        assertThat(accessDeniedResp.getBody().errorCode()).isEqualTo("E0005");

        ResponseEntity<AppErrorModel> dupResp = advice.handleConflict(new DuplicateKeyException("dup key"));
        assertThat(dupResp.getStatusCode().value()).isEqualTo(409);
        assertThat(dupResp.getBody().errorCode()).isEqualTo("E0006");

        ResponseEntity<AppErrorModel> optLockResp =
                advice.handleConflict(new OptimisticLockingFailureException("version mismatch"));
        assertThat(optLockResp.getStatusCode().value()).isEqualTo(409);
        assertThat(optLockResp.getBody().errorCode()).isEqualTo("E0006");

        ResponseEntity<AppErrorModel> timeoutResp =
                advice.handleUpstreamTimeout(new ResourceAccessException("timed out"));
        assertThat(timeoutResp.getStatusCode().value()).isEqualTo(504);
        assertThat(timeoutResp.getBody().errorCode()).isEqualTo("E0036");

        ResponseEntity<AppErrorModel> badGatewayResp =
                advice.handleUpstreamHttpError(
                        new RestClientResponseException(
                                "upstream 500",
                                500,
                                "Internal Server Error",
                                HttpHeaders.EMPTY,
                                new byte[0],
                                StandardCharsets.UTF_8));
        assertThat(badGatewayResp.getStatusCode().value()).isEqualTo(502);
        assertThat(badGatewayResp.getBody().errorCode()).isEqualTo("E0035");

        ResponseEntity<AppErrorModel> jsonResp =
                advice.handleUnreadableJson(new HttpMessageNotReadableException("bad json", (HttpInputMessage) null));
        assertThat(jsonResp.getStatusCode().value()).isEqualTo(400);
        assertThat(jsonResp.getBody().errorCode()).isEqualTo("E0016");

        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "req");
        bindingResult.addError(
                new FieldError(
                        "req", "password", "super-secret-rejected", false, new String[] {"Size"}, null, "too short"));
        MethodArgumentNotValidException notValidEx = mock(MethodArgumentNotValidException.class);
        when(notValidEx.getBindingResult()).thenReturn(bindingResult);
        ResponseEntity<AppErrorModel> fieldValidResp = advice.handleMethodArgumentNotValid(notValidEx);
        assertThat(fieldValidResp.getStatusCode().value()).isEqualTo(400);
        assertThat(fieldValidResp.getBody().errorCode()).isEqualTo("E0039");

        ResponseEntity<AppErrorModel> constraintResp =
                advice.handleConstraintViolation(new ConstraintViolationException("invalid", Set.of()));
        assertThat(constraintResp.getStatusCode().value()).isEqualTo(400);
        assertThat(constraintResp.getBody().errorCode()).isEqualTo("E0039");

        ResponseEntity<AppErrorModel> mismatchResp =
                advice.handleTypeMismatch(
                        new MethodArgumentTypeMismatchException(
                                "abc", Integer.class, "daysBack", null, new NumberFormatException()));
        assertThat(mismatchResp.getStatusCode().value()).isEqualTo(400);
        assertThat(mismatchResp.getBody().errorCode()).isEqualTo("E0001");

        ResponseEntity<AppErrorModel> methodResp =
                advice.handleMethodNotSupported(new HttpRequestMethodNotSupportedException("PATCH"));
        assertThat(methodResp.getStatusCode().value()).isEqualTo(405);
        assertThat(methodResp.getBody().errorCode()).isEqualTo("E0037");

        ResponseEntity<AppErrorModel> mediaResp =
                advice.handleMediaTypeNotSupported(
                        new HttpMediaTypeNotSupportedException(
                                MediaType.TEXT_PLAIN, java.util.List.of(MediaType.APPLICATION_JSON)));
        assertThat(mediaResp.getStatusCode().value()).isEqualTo(415);
        assertThat(mediaResp.getBody().errorCode()).isEqualTo("E0038");

        ResponseEntity<AppErrorModel> runtimeResp =
                advice.handleUnexpectedRuntime(new IllegalStateException("unexpected failure"));
        assertThat(runtimeResp.getStatusCode().value()).isEqualTo(500);
        assertThat(runtimeResp.getBody().errorCode()).isEqualTo("E0007");
    }
}

package it.unipi.monstertamers.playerservice.onboarding;

import java.io.IOException;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes={OnboardingController.class, PlayerSnapshotController.class})
public class OnboardingErrors {
    public record Error(String code,String message,boolean retryable,String correlationId) { }
    public static String correlation(HttpServletRequest request,HttpServletResponse response) {
        String value=response.getHeader("X-Correlation-Id");
        if(value==null){value=UUID.randomUUID().toString();response.setHeader("X-Correlation-Id",value);}
        return value;
    }
    public static void write(HttpServletRequest request,HttpServletResponse response,int status,String code) throws IOException {
        response.setStatus(status);response.setContentType("application/json");
        response.getWriter().write(OnboardingJson.mapper().writeValueAsString(new Error(code,code,false,correlation(request,response))));
    }
    @ExceptionHandler(OnboardingException.class)
    public ResponseEntity<Error> handle(OnboardingException error,HttpServletRequest request,HttpServletResponse response) {
        return ResponseEntity.status(error.status()).body(new Error(error.code(),error.code(),error.retryable(),correlation(request,response)));
    }
    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,
        org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Error> invalid(HttpServletRequest request,HttpServletResponse response) {
        return handle(new OnboardingException(400,"INVALID_REQUEST",false),request,response);
    }
    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    public ResponseEntity<Error> unavailable(HttpServletRequest request,HttpServletResponse response) {
        return handle(OnboardingException.unavailable(),request,response);
    }
}

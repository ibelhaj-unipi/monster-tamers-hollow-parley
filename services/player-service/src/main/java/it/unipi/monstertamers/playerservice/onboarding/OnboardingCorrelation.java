package it.unipi.monstertamers.playerservice.onboarding;

import java.io.IOException;
import java.util.UUID;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

public final class OnboardingCorrelation extends OncePerRequestFilter {
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)
            throws ServletException,IOException {
        String id=request.getHeader("X-Correlation-Id");
        response.setHeader("X-Correlation-Id",id!=null && id.matches("[A-Za-z0-9._:-]{1,128}") ? id : UUID.randomUUID().toString());
        chain.doFilter(request,response);
    }
}

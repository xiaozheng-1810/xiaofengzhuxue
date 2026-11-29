package com.xiaofengzhuxue.identity.security;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.identity.service.AccountService;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

@Configuration
public class SecurityConfiguration {
    private static final String[] ANONYMOUS_WRITES = {
            "/api/auth/login", "/api/auth/registrations/student", "/api/auth/registrations/employer"
    };

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, AccountService accounts, SecurityResponses responses,
                                 CsrfTokenRepository csrf) throws Exception {
        return http
                .securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()))
                .requestCache(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .csrf(config -> config.csrfTokenRepository(csrf))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) ->
                                responses.write(response, ApiException.unauthenticated()))
                        .accessDeniedHandler((request, response, error) -> {
                            if (error instanceof CsrfException) {
                                boolean anonymousWrite = java.util.Arrays.asList(ANONYMOUS_WRITES)
                                        .contains(request.getServletPath());
                                boolean hasSession = SecurityContextHolder.getContext().getAuthentication() != null;
                                responses.write(response, anonymousWrite || hasSession
                                        ? ApiException.csrfInvalid() : ApiException.unauthenticated());
                            } else {
                                responses.write(response, ApiException.forbidden());
                            }
                        }))
                .addFilterBefore(new SessionAuthenticationFilter(accounts, responses), CsrfFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/csrf", "/api/dictionaries/*", "/api/posts", "/api/posts/*").permitAll()
                        .requestMatchers(HttpMethod.POST, ANONYMOUS_WRITES).permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .build();
    }
}

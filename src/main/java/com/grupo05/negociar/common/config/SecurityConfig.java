package com.grupo05.negociar.common.config;

import com.grupo05.negociar.service.seguridad.JwtAuthenticationFilter;
import com.grupo05.negociar.service.seguridad.SessionAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Value("${app.security.allow-hf-iframe:false}")
    private boolean allowHfIframe;

    @Bean
    UserDetailsService noPasswordAuthenticationUsers() {
        return username -> {
            throw new UsernameNotFoundException("El acceso se realiza mediante sesión web o token JWT");
        };
    }

    @Bean
    FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterServletRegistration(
            JwtAuthenticationFilter jwtAuthenticationFilter) {
        FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(jwtAuthenticationFilter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    FilterRegistrationBean<SessionAuthenticationFilter> sessionFilterServletRegistration(
            SessionAuthenticationFilter sessionAuthenticationFilter) {
        FilterRegistrationBean<SessionAuthenticationFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(sessionAuthenticationFilter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    @Order(0)
    SecurityFilterChain actuatorSecurityFilterChain(
            HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter) throws Exception {
        return http
                .securityMatcher("/actuator/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(
                                "/actuator/health",
                                "/actuator/health/**",
                                "/actuator/info",
                                "/actuator/prometheus")
                        .permitAll()
                        .anyRequest().hasRole("ADMIN"))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.getWriter().write("{\"error\":\"Autenticación requerida\"}");
                        })
                        .accessDeniedHandler((request, response, exception) -> {
                            log.warn("Spring Security denied actuator request: method={} path={} reason={}",
                                    request.getMethod(), request.getRequestURI(),
                                    exception.getClass().getSimpleName());
                            response.sendError(HttpServletResponse.SC_FORBIDDEN);
                        }))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    @Order(1)
    SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter) throws Exception {
        return http
                .securityMatcher("/api/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/auth/login").permitAll()
                        .requestMatchers("/api/inventario/**", "/api/distribucion/**")
                        .hasRole("ADMIN")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().denyAll())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.getWriter().write("{\"error\":\"Autenticación requerida\"}");
                        })
                        .accessDeniedHandler((request, response, exception) -> {
                            log.warn("Spring Security denied request: method={} path={} reason={}",
                                    request.getMethod(), request.getRequestURI(),
                                    exception.getClass().getSimpleName());
                            response.sendError(HttpServletResponse.SC_FORBIDDEN);
                        }))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain webSecurityFilterChain(
            HttpSecurity http, SessionAuthenticationFilter sessionAuthenticationFilter) throws Exception {
        if (allowHfIframe) {
            http.headers(headers -> headers
                    .frameOptions(frame -> frame.disable())
                    .contentSecurityPolicy(csp -> csp.policyDirectives(
                            "frame-ancestors 'self' https://huggingface.co https://*.hf.space")));
        }
        return http
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(
                                "/login", "/error", "/css/**", "/js/**", "/images/**", "/favicon.ico")
                        .permitAll()
                        .requestMatchers("/pickings/**").hasAnyRole("ADMIN", "ALMACENERO")
                        .requestMatchers("/", "/inicio").hasAnyRole("ADMIN", "USUARIO")
                        .requestMatchers("/logout").hasAnyRole("ADMIN", "ALMACENERO", "USUARIO")
                        .anyRequest().hasRole("ADMIN"))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/login"))
                        .accessDeniedHandler((request, response, exception) -> {
                            log.warn("Spring Security denied request: method={} path={} reason={}",
                                    request.getMethod(), request.getRequestURI(),
                                    exception.getClass().getSimpleName());
                            response.sendError(HttpServletResponse.SC_FORBIDDEN);
                        }))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .addFilterBefore(sessionAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}

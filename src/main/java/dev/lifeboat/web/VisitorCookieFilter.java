package dev.lifeboat.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Gives each visitor an anonymous id in a cookie when missing; the counts that use it live in memory only. */
@Component
class VisitorCookieFilter extends OncePerRequestFilter {

    static final String COOKIE = "lifeboat_visitor";
    static final String ATTRIBUTE = "lifeboat.visitor";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String visitor = null;
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (COOKIE.equals(cookie.getName()) && valid(cookie.getValue())) {
                    visitor = cookie.getValue();
                }
            }
        }
        if (visitor == null) {
            visitor = UUID.randomUUID().toString();
            response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, visitor)
                    .path("/").httpOnly(true).sameSite("Lax").build().toString());
        }
        request.setAttribute(ATTRIBUTE, visitor);
        chain.doFilter(request, response);
    }

    /** The visitor id the filter put on the request, or "anonymous" when there is none. */
    static String visitorId(HttpServletRequest request) {
        Object attribute = request.getAttribute(ATTRIBUTE);
        return attribute instanceof String id ? id : "anonymous";
    }

    private static boolean valid(String value) {
        return value != null && !value.isBlank() && value.length() <= 64 && value.matches("[A-Za-z0-9-]+");
    }
}

package com.ridebokking.security;

import com.ridebokking.auth.UserSessionRepository;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reads "Authorization: Bearer <token>". Besides the token signature it checks the database, so
 * suspension, account deletion and logout take effect at once (not only when the token expires).
 * Roles are read fresh from the database, so a role change also takes effect at once.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwt;
    private final UserRepository users;
    private final UserSessionRepository sessions;

    public JwtAuthFilter(JwtService jwt, UserRepository users, UserSessionRepository sessions) {
        this.jwt = jwt;
        this.users = users;
        this.sessions = sessions;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        String token = null;
        if (header != null && header.startsWith("Bearer ")) {
            token = header.substring(7);
        } else if (req.getRequestURI().startsWith("/ws")) {
            token = req.getParameter("access_token"); // WebSocket clients cannot always set headers
        }
        if (token != null) {
            AuthUser parsed = jwt.parse(token);
            if (parsed != null) {
                User u = users.findById(parsed.id()).orElse(null);
                boolean sessionOk = sessions.findById(parsed.sessionId()).map(s -> s.isActive()).orElse(false);
                if (u != null && User.ACTIVE.equals(u.getStatus()) && sessionOk) {
                    AuthUser current = new AuthUser(u.getId(), java.util.Set.copyOf(u.getRoles()), parsed.sessionId());
                    var auths = JwtService.authorities(current.roles()).stream().map(SimpleGrantedAuthority::new).toList();
                    var authentication = new UsernamePasswordAuthenticationToken(current, null, auths);
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            }
        }
        chain.doFilter(req, res);
    }
}

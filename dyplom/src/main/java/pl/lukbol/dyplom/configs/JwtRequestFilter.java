package pl.lukbol.dyplom.configs;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import pl.lukbol.dyplom.common.Messages;
import pl.lukbol.dyplom.common.SecurityPaths;
import pl.lukbol.dyplom.utilities.JwtUtil;

import java.io.IOException;


@RequiredArgsConstructor
public class JwtRequestFilter extends OncePerRequestFilter {

    private static final AntPathMatcher pathMatcher = new AntPathMatcher();
    private final JwtUtil jwtUtil;
    private final CustomUserDetailsService customUserDetailsService;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return SecurityPaths.skipFilterUrls.stream()
                .anyMatch(pattern -> pathMatcher.match(pattern, path));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String jwt = jwtUtil.extractJwtFromRequest(request);

        if (jwt == null || jwtUtil.isTokenBlacklisted(jwt)) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, Messages.TOKEN_INVALID_OR_EXPIRED);
            return;
        }

        UserDetails userDetails;
        try {
            String username = jwtUtil.extractUsername(jwt);
            if (username == null) {
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, Messages.TOKEN_INVALID_OR_EXPIRED);
                return;
            }
            userDetails = customUserDetailsService.loadUserByUsername(username);
            if (!userDetails.isEnabled() || !jwtUtil.validateToken(jwt, userDetails.getUsername())) {
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, Messages.TOKEN_INVALID_OR_EXPIRED);
                return;
            }
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException ex) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, Messages.TOKEN_INVALID_OR_EXPIRED);
            return;
        }

        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        chain.doFilter(request, response);
    }
}

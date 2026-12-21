package pl.lukbol.dyplom.unitTests;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.util.ReflectionTestUtils;
import pl.lukbol.dyplom.classes.Role;
import pl.lukbol.dyplom.classes.User;
import pl.lukbol.dyplom.configs.CustomOAuth2UserService;
import pl.lukbol.dyplom.configs.CustomUserDetailsService;
import pl.lukbol.dyplom.configs.JwtRequestFilter;
import pl.lukbol.dyplom.controllers.LoginController;
import pl.lukbol.dyplom.repositories.ConversationRepository;
import pl.lukbol.dyplom.repositories.RoleRepository;
import pl.lukbol.dyplom.repositories.UserRepository;
import pl.lukbol.dyplom.services.OAuth2CodeService;
import pl.lukbol.dyplom.utilities.JwtUtil;
import pl.lukbol.dyplom.utilities.UserUtils;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AccountEnabledSecurityTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void userDetailsReflectDatabaseEnabledFlag() {
        UserRepository users = mock(UserRepository.class);
        User user = new User("Jan", "jan@example.test", "encoded", false);
        user.setRole(new Role("ROLE_CLIENT"));
        when(users.findOptionalByEmail("jan@example.test")).thenReturn(Optional.of(user));
        CustomUserDetailsService service = new CustomUserDetailsService(users);

        assertThat(service.loadUserByUsername("jan@example.test").isEnabled()).isFalse();

        user.setEnabled(true);
        assertThat(service.loadUserByUsername("jan@example.test").isEnabled()).isTrue();
    }

    @Test
    void localUserRegistrationCreatesEnabledAccount() {
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode("plaintext")).thenReturn("encoded");
        UserUtils utils = new UserUtils(
                mock(JavaMailSender.class), mock(UserRepository.class),
                mock(ConversationRepository.class), encoder);

        User user = utils.createUser("Jan", "jan@example.test", "plaintext");

        assertThat(user.isEnabled()).isTrue();
        assertThat(user.getPassword()).isEqualTo("encoded");
    }

    @Test
    void oauth2RejectsDisabledExistingAccount() {
        UserRepository users = mock(UserRepository.class);
        RoleRepository roles = mock(RoleRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        CustomOAuth2UserService service = new CustomOAuth2UserService(users, roles, encoder);
        DefaultOAuth2UserService delegate = mock(DefaultOAuth2UserService.class);
        ReflectionTestUtils.setField(service, "delegate", delegate);
        OAuth2UserRequest request = mock(OAuth2UserRequest.class);
        when(delegate.loadUser(request)).thenReturn(googleUser("jan@example.test"));

        User disabled = new User("Jan", "jan@example.test", "encoded", false);
        disabled.setRole(new Role("ROLE_CLIENT"));
        when(users.findOptionalByEmail("jan@example.test")).thenReturn(Optional.of(disabled));

        assertThatThrownBy(() -> service.loadUser(request))
                .isInstanceOf(OAuth2AuthenticationException.class);
        verify(users, never()).save(any(User.class));
    }

    @Test
    void oauth2CreatesEnabledAccount() {
        UserRepository users = mock(UserRepository.class);
        RoleRepository roles = mock(RoleRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        CustomOAuth2UserService service = new CustomOAuth2UserService(users, roles, encoder);
        DefaultOAuth2UserService delegate = mock(DefaultOAuth2UserService.class);
        ReflectionTestUtils.setField(service, "delegate", delegate);
        OAuth2UserRequest request = mock(OAuth2UserRequest.class);
        when(delegate.loadUser(request)).thenReturn(googleUser("new@example.test"));
        when(users.findOptionalByEmail("new@example.test")).thenReturn(Optional.empty());
        when(roles.findByName("ROLE_CLIENT")).thenReturn(new Role("ROLE_CLIENT"));
        when(encoder.encode(anyString())).thenReturn("encoded");
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(service.loadUser(request).getName()).isEqualTo("new@example.test");
        verify(users).save(argThat(user -> user.isEnabled()
                && "new@example.test".equals(user.getEmail())
                && "encoded".equals(user.getPassword())));
    }

    @Test
    void disabledUserCannotUsePreviouslyIssuedJwt() throws Exception {
        JwtUtil jwt = mock(JwtUtil.class);
        CustomUserDetailsService users = mock(CustomUserDetailsService.class);
        JwtRequestFilter filter = new JwtRequestFilter(jwt, users);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/user");
        request.setServletPath("/user");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        when(jwt.extractJwtFromRequest(request)).thenReturn("jwt");
        when(jwt.extractUsername("jwt")).thenReturn("jan@example.test");
        when(users.loadUserByUsername("jan@example.test")).thenReturn(details(false));

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(chain, never()).doFilter(any(), any());
        verify(jwt, never()).validateToken(anyString(), anyString());
    }

    @Test
    void enabledUserCanStillUseValidJwt() throws Exception {
        JwtUtil jwt = mock(JwtUtil.class);
        CustomUserDetailsService users = mock(CustomUserDetailsService.class);
        JwtRequestFilter filter = new JwtRequestFilter(jwt, users);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/user");
        request.setServletPath("/user");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        when(jwt.extractJwtFromRequest(request)).thenReturn("jwt");
        when(jwt.extractUsername("jwt")).thenReturn("jan@example.test");
        when(users.loadUserByUsername("jan@example.test")).thenReturn(details(true));
        when(jwt.validateToken("jwt", "jan@example.test")).thenReturn(true);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        verify(chain).doFilter(request, response);
    }

    @Test
    void oauth2ExchangeRejectsAccountDisabledAfterCodeWasIssued() {
        AuthenticationManager authentication = mock(AuthenticationManager.class);
        JwtUtil jwt = mock(JwtUtil.class);
        CustomUserDetailsService users = mock(CustomUserDetailsService.class);
        OAuth2CodeService codes = mock(OAuth2CodeService.class);
        LoginController controller = new LoginController(authentication, jwt, users, codes);
        when(codes.consumeCode("one-time-code")).thenReturn("jan@example.test");
        when(users.loadUserByUsername("jan@example.test")).thenReturn(details(false));

        assertThatThrownBy(() -> controller.exchange(new LoginController.OAuth2ExchangeRequest("one-time-code")))
                .isInstanceOf(DisabledException.class);
        verify(jwt, never()).generateToken(anyString());
    }

    @Test
    void oauth2ExchangeIssuesJwtForEnabledAccount() {
        AuthenticationManager authentication = mock(AuthenticationManager.class);
        JwtUtil jwt = mock(JwtUtil.class);
        CustomUserDetailsService users = mock(CustomUserDetailsService.class);
        OAuth2CodeService codes = mock(OAuth2CodeService.class);
        LoginController controller = new LoginController(authentication, jwt, users, codes);
        when(codes.consumeCode("one-time-code")).thenReturn("jan@example.test");
        when(users.loadUserByUsername("jan@example.test")).thenReturn(details(true));
        when(jwt.generateToken("jan@example.test")).thenReturn("signed-jwt");

        var result = controller.exchange(new LoginController.OAuth2ExchangeRequest("one-time-code"));

        assertThat(result.getBody()).isNotNull();
        assertThat(result.getBody().token()).isEqualTo("signed-jwt");
    }

    private static UserDetails details(boolean enabled) {
        return new org.springframework.security.core.userdetails.User(
                "jan@example.test", "encoded", enabled, true, true, true,
                List.of(new SimpleGrantedAuthority("ROLE_CLIENT")));
    }

    private static DefaultOAuth2User googleUser(String email) {
        return new DefaultOAuth2User(
                List.of(new SimpleGrantedAuthority("ROLE_CLIENT")),
                Map.of("email", email, "name", "Jan"), "email");
    }
}

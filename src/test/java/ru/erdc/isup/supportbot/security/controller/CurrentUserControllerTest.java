package ru.erdc.isup.supportbot.security.controller;



import java.util.HexFormat;
import org.apache.commons.lang3.SerializationUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtBearerTokenAuthenticationConverter;
import org.springframework.test.web.servlet.MockMvc;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@DisplayName("Интеграционный тест контроллера CurrentUserController")
class CurrentUserControllerTest extends AbstractIntegrationTest {

    private static final String ME_PATH = "/me";

    @Autowired
    private MockMvc mockMvc;

    @Nested
    @DisplayName("Тест метода me")
    class Me {

        @Test
        @DisplayName("Тест метода me с результатом получения ID текущего пользователя")
        void givenBearerToken_whenMe_thenReturnsCurrentUserId() throws Exception {
            // given
            AbstractAuthenticationToken token = bearerToken(jwt()
                    .subject("00000000-0000-4000-8000-000000000001")
                    .build());

            // when
            var response = mockMvc.perform(get(ME_PATH).with(authentication(token)));

            // then
            response.andExpect(status().isOk())
                    .andExpect(content().json("{\"userId\":\"00000000-0000-4000-8000-000000000001\"}", true))
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
        }

        @Test
        @DisplayName("Тест метода me с результатом получения ID второго пользователя из сериализованного токена")
        void givenSecondSerializedBearerToken_whenMe_thenReturnsSecondUserId() throws Exception {
            // given
            AbstractAuthenticationToken token = bearerToken(jwt()
                    .subject("00000000-0000-4000-8000-000000000002")
                    .build());
            String principal = serializedPrincipal(token);

            // when
            var response = mockMvc.perform(get(ME_PATH).header("principal", principal));

            // then
            response.andExpect(status().isOk())
                    .andExpect(content().json("{\"userId\":\"00000000-0000-4000-8000-000000000002\"}", true));
        }

        @Test
        @DisplayName("Тест метода me с результатом пустого ответа 401 без аутентификации")
        void givenNoAuthentication_whenMe_thenReturnsEmptyUnauthorized() throws Exception {
            // given
            String path = ME_PATH;

            // when
            var response = mockMvc.perform(get(path));

            // then
            response.andExpect(status().isUnauthorized())
                    .andExpect(content().string(""));
        }

        @Test
        @DisplayName("Тест метода me с результатом пустого ответа 401 для системного контекста")
        void givenSystemHeader_whenMe_thenReturnsEmptyUnauthorized() throws Exception {
            // given
            String systemToken = "test-system-token";

            // when
            var response = mockMvc.perform(get(ME_PATH).header("system", systemToken));

            // then
            response.andExpect(status().isUnauthorized())
                    .andExpect(content().string(""));
        }

        @Test
        @DisplayName("Тест метода me с результатом пустого ответа 401 для неподдерживаемой аутентификации")
        void givenAuthenticatedUnsupportedToken_whenMe_thenReturnsEmptyUnauthorized() throws Exception {
            // given
            UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                    "unsupported-user", "credentials", AuthorityUtils.NO_AUTHORITIES);

            // when
            var response = mockMvc.perform(get(ME_PATH).with(authentication(token)));

            // then
            response.andExpect(status().isUnauthorized())
                    .andExpect(content().string(""));
        }

        @Test
        @DisplayName("Тест метода me с результатом пустого ответа 401 для пустого sub")
        void givenEmptySubject_whenMe_thenReturnsEmptyUnauthorized() throws Exception {
            // given
            AbstractAuthenticationToken token = bearerToken(jwt().subject("").build());

            // when
            var response = mockMvc.perform(get(ME_PATH).with(authentication(token)));

            // then
            response.andExpect(status().isUnauthorized())
                    .andExpect(content().string(""));
        }

        @Test
        @DisplayName("Тест метода me с результатом пустого ответа 401 при отсутствии sub")
        void givenMissingSubject_whenMe_thenReturnsEmptyUnauthorized() throws Exception {
            // given
            AbstractAuthenticationToken token = bearerToken(jwt().build());

            // when
            var response = mockMvc.perform(get(ME_PATH).with(authentication(token)));

            // then
            response.andExpect(status().isUnauthorized())
                    .andExpect(content().string(""));
        }
    }

    private Jwt.Builder jwt() {
        return Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .claim("client_id", "support-bot-test");
    }

    private AbstractAuthenticationToken bearerToken(Jwt jwt) {
        return new JwtBearerTokenAuthenticationConverter().convert(jwt);
    }

    private String serializedPrincipal(Authentication authentication) {
        return HexFormat.of().formatHex(SerializationUtils.serialize(authentication));
    }
}

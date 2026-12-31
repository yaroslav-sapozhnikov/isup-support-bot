package ru.erdc.isup.supportbot.security.service;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthentication;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** Определяет владельца данных только из пользовательского Bearer-контекста. */
@Service
public class CurrentUserService {

    /** Возвращает непустой JWT sub; системный и неподдерживаемый контекст отклоняет с 401. */
    public String getCurrentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof BearerTokenAuthentication bearerToken
                && bearerToken.isAuthenticated()
                && StringUtils.hasText(bearerToken.getName())) {
            return bearerToken.getName();
        }
        throw new AuthenticationCredentialsNotFoundException("Текущий пользователь не аутентифицирован");
    }
}

package ru.erdc.isup.supportbot.common.exception;

import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.exception.ProviderResponseException;
import ru.erdc.isup.supportbot.common.enumeration.ErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;

/** Единое преобразование ошибок API в ProblemDetail. */
@RestControllerAdvice
public class ApiExceptionHandler {

    /** Возвращает 400 для ошибок валидации и разбора запроса. */
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class, MaxUploadSizeExceededException.class,
            MissingServletRequestParameterException.class, MissingServletRequestPartException.class})
    public ResponseEntity<ProblemDetail> validation(Exception exception) {
        return problem(HttpStatus.BAD_REQUEST, "Некорректный запрос", "Проверьте параметры запроса",
                ErrorCode.VALIDATION_ERROR.name());
    }

    /** Скрывает различие между чужим и несуществующим диалогом. */
    @ExceptionHandler(DialogNotFoundException.class)
    public ResponseEntity<ProblemDetail> notFound() {
        return problem(HttpStatus.NOT_FOUND, "Диалог не найден", "Диалог не найден", ErrorCode.DIALOG_NOT_FOUND.name());
    }

    /** Сообщает о запрете новых сообщений в закрытом диалоге. */
    @ExceptionHandler(DialogClosedException.class)
    public ResponseEntity<ProblemDetail> closed() {
        return problem(HttpStatus.CONFLICT, "Диалог завершён", "Новые сообщения недоступны в завершённом диалоге",
                ErrorCode.DIALOG_CLOSED.name());
    }

    /** Сообщает о повторном использовании ключа создания с другим текстом. */
    @ExceptionHandler(RequestIdConflictException.class)
    public ResponseEntity<ProblemDetail> requestConflict() {
        return problem(HttpStatus.CONFLICT, "Конфликт идентификатора запроса",
                "requestId уже использован для другого текста", ErrorCode.REQUEST_ID_CONFLICT.name());
    }

    /** Возвращает безопасный код конфликта текущей операции диалога. */
    @ExceptionHandler(DialogOperationException.class)
    public ResponseEntity<ProblemDetail> dialogOperation(DialogOperationException exception) {
        return problem(HttpStatus.CONFLICT, "Операция диалога недоступна",
                "Диалог уже обрабатывает другую операцию", exception.code().name());
    }

    /** Выбирает HTTP-статус по коду операции с обращением или оценкой. */
    @ExceptionHandler(RequestOperationException.class)
    public ResponseEntity<ProblemDetail> requestOperation(RequestOperationException exception) {
        HttpStatus status = switch (exception.code()) {
            case DRAFT_NOT_FOUND, REQUEST_NOT_FOUND, FEEDBACK_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case VALIDATION_ERROR -> HttpStatus.BAD_REQUEST;
            default -> HttpStatus.CONFLICT;
        };
        return problem(status, "Операция с записью недоступна",
                "Проверьте состояние записи, обязательные поля и номер редакции", exception.code().name());
    }

    /** Возвращает сохранённую ошибку провайдера с идентификатором диалога. */
    @ExceptionHandler(ProviderResponseException.class)
    public ResponseEntity<ProblemDetail> provider(ProviderResponseException exception) {
        HttpStatus status = exception.errorCode() == ProviderErrorCode.PROVIDER_INVALID_RESPONSE
                ? HttpStatus.BAD_GATEWAY : HttpStatus.SERVICE_UNAVAILABLE;
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, "Сервис консультации временно недоступен");
        body.setTitle("Ошибка провайдера");
        body.setInstance(URI.create("about:blank"));
        body.setProperty("code", exception.errorCode().name());
        body.setProperty("dialogId", exception.dialogId());
        return ResponseEntity.status(status).body(body);
    }

    /** Возвращает 400 для нарушений ограничений Markdown-документа. */
    @ExceptionHandler(KnowledgeValidationException.class)
    public ResponseEntity<ProblemDetail> knowledgeValidation(KnowledgeValidationException exception) {
        return problem(HttpStatus.BAD_REQUEST, "Некорректный документ",
                "Проверьте название, формат, размер и содержимое Markdown", exception.code().name());
    }

    /** Выбирает HTTP-статус по коду операции с базой знаний. */
    @ExceptionHandler(KnowledgeOperationException.class)
    public ResponseEntity<ProblemDetail> knowledgeOperation(KnowledgeOperationException exception) {
        HttpStatus status = switch (exception.code()) {
            case KNOWLEDGE_DOCUMENT_NOT_FOUND, KNOWLEDGE_CHUNK_NOT_FOUND -> HttpStatus.NOT_FOUND;
            default -> HttpStatus.CONFLICT;
        };
        return problem(status, "Операция корпуса недоступна",
                "Проверьте название, содержимое, embedding-профиль и состояние документа", exception.code().name());
    }

    /** Возвращает безопасную ошибку внешнего AI без технических деталей ответа. */
    @ExceptionHandler(ProviderException.class)
    public ResponseEntity<ProblemDetail> knowledgeProvider(ProviderException exception) {
        HttpStatus status = exception.errorCode() == ProviderErrorCode.PROVIDER_INVALID_RESPONSE
                ? HttpStatus.BAD_GATEWAY : HttpStatus.SERVICE_UNAVAILABLE;
        return problem(status, "Ошибка провайдера", "Сервис консультации временно недоступен",
                exception.errorCode().name());
    }

    /** Возвращает 401 без тела для неавторизованного запроса. */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Void> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    /** Возвращает 404 без тела для отсутствующего статического ресурса. */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Void> noResource() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
    }

    /** Скрывает детали непредвиденной ошибки за общим ProblemDetail. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> internal() {
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Внутренняя ошибка", "Не удалось выполнить запрос",
                ErrorCode.INTERNAL_ERROR.name());
    }

    /** Формирует ProblemDetail с безопасным прикладным кодом. */
    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String title, String detail, String code) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
        body.setTitle(title);
        body.setInstance(URI.create("about:blank"));
        body.setProperty("code", code);
        return ResponseEntity.status(status).body(body);
    }
}

package com.g01.incident.exception;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.Result;
import com.g01.incident.common.context.RequestContext;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理器：把各类异常统一映射为标准 Result 响应。
 *
 * <p>安全红线：响应体只返回安全提示与 requestId，绝不回显异常堆栈、SQL、明文密码或密钥。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<Object>> handleBusiness(BusinessException ex) {
        ErrorCode errorCode = ex.getErrorCode();
        log.warn("business error: code={}, requestId={}, message={}",
                errorCode.code(), RequestContext.currentRequestId(), ex.getMessage());
        return ResponseEntity.status(errorCode.httpStatus())
                .body(Result.fail(errorCode, ex.getMessage(), ex.getDetails()));
    }

    /** 请求体字段校验失败（@Valid）：data 中返回 fieldErrors 数组。 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Object>> handleInvalidBody(MethodArgumentNotValidException ex) {
        List<Map<String, String>> fieldErrors = new ArrayList<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("field", fieldError.getField());
            item.put("message", fieldError.getDefaultMessage());
            fieldErrors.add(item);
        }
        log.warn("param invalid: requestId={}, fields={}",
                RequestContext.currentRequestId(), fieldErrors.size());
        return badRequest("请求参数校验未通过", Map.of("fieldErrors", fieldErrors));
    }

    /** 方法参数级校验失败（@Validated + 路径/查询参数约束）。 */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<Object>> handleConstraintViolation(ConstraintViolationException ex) {
        List<Map<String, String>> fieldErrors = new ArrayList<>();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("field", String.valueOf(violation.getPropertyPath()));
            item.put("message", violation.getMessage());
            fieldErrors.add(item);
        }
        return badRequest("请求参数校验未通过", Map.of("fieldErrors", fieldErrors));
    }

    /** 请求体无法解析：JSON 语法错误，或携带了契约未声明的多余字段。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Object>> handleUnreadable(HttpMessageNotReadableException ex) {
        log.warn("body unreadable: requestId={}", RequestContext.currentRequestId());
        return badRequest("请求体格式不合法或包含契约未声明的字段", null);
    }

    @ExceptionHandler({
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
            HttpRequestMethodNotSupportedException.class
    })
    public ResponseEntity<Result<Object>> handleBadRequest(Exception ex) {
        log.warn("bad request: requestId={}, type={}",
                RequestContext.currentRequestId(), ex.getClass().getSimpleName());
        return badRequest("请求参数或请求方法不合法", null);
    }

    /** 唯一键冲突：具体违约约束由业务层转译为 40902 / 40904 等更精确的业务码。 */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<Result<Object>> handleDuplicateKey(DuplicateKeyException ex) {
        log.warn("duplicate key: requestId={}", RequestContext.currentRequestId());
        return ResponseEntity.status(ErrorCode.DUPLICATE_RESOURCE.httpStatus())
                .body(Result.fail(ErrorCode.DUPLICATE_RESOURCE, "唯一标识已被占用"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Result<Object>> handleNoResource(NoResourceFoundException ex) {
        return ResponseEntity.status(ErrorCode.RESOURCE_NOT_FOUND.httpStatus())
                .body(Result.fail(ErrorCode.RESOURCE_NOT_FOUND, "目标资源不存在"));
    }

    /** 兜底：任何未预期异常均返回 50000 并完整回滚，仅服务端日志保留排查线索。 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Object>> handleUnexpected(Exception ex) {
        log.error("unexpected error: requestId={}, type={}",
                RequestContext.currentRequestId(), ex.getClass().getName(), ex);
        return ResponseEntity.status(ErrorCode.SYSTEM_ERROR.httpStatus())
                .body(Result.fail(ErrorCode.SYSTEM_ERROR, "系统内部错误，请记录 requestId 后联系运维排查"));
    }

    private ResponseEntity<Result<Object>> badRequest(String message, Object details) {
        return ResponseEntity.status(ErrorCode.PARAM_INVALID.httpStatus())
                .body(Result.fail(ErrorCode.PARAM_INVALID, message, details));
    }
}

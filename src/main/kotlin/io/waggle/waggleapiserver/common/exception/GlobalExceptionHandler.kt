package io.waggle.waggleapiserver.common.exception

import io.waggle.waggleapiserver.common.dto.response.ErrorResponse
import io.waggle.waggleapiserver.common.infrastructure.discord.DiscordErrorContext
import io.waggle.waggleapiserver.common.infrastructure.discord.DiscordWebhookClient
import jakarta.servlet.http.HttpServletRequest
import org.hibernate.exception.ConstraintViolationException
import org.springframework.beans.TypeMismatchException
import org.springframework.beans.factory.ObjectProvider
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.validation.FieldError
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.ServletWebRequest
import org.springframework.web.context.request.WebRequest
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler
import tools.jackson.databind.DatabindException
import tools.jackson.databind.exc.InvalidNullException

@RestControllerAdvice
class GlobalExceptionHandler(
    discordWebhookClientProvider: ObjectProvider<DiscordWebhookClient>,
) : ResponseEntityExceptionHandler() {
    private val discordWebhookClient = discordWebhookClientProvider.getIfAvailable()

    @ExceptionHandler(BusinessException::class)
    fun handleBusinessException(e: BusinessException): ResponseEntity<ErrorResponse> {
        if (e.errorCode.status.is5xxServerError) {
            logger.error("Business exception occurred: ${e.errorCode}", e)
        } else {
            logger.warn("Business exception occurred: ${e.errorCode} - ${e.message}")
        }
        val errorResponse =
            ErrorResponse(
                status = e.errorCode.status.value(),
                code = e.errorCode.name,
                message = e.errorCode.message,
                detail = e.message,
            )
        return ResponseEntity
            .status(e.errorCode.status)
            .body(errorResponse)
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun handleMethodArgumentTypeMismatchException(
        e: MethodArgumentTypeMismatchException,
    ): ResponseEntity<ErrorResponse> {
        logger.warn("Type mismatch exception occurred: ${e.message}")
        val detail =
            "Invalid type for parameter '${e.name}': expected ${e.requiredType?.simpleName}"
        val errorResponse =
            ErrorResponse(
                status = ErrorCode.INVALID_TYPE_VALUE.status.value(),
                code = ErrorCode.INVALID_TYPE_VALUE.name,
                message = ErrorCode.INVALID_TYPE_VALUE.message,
                detail = detail,
            )
        return ResponseEntity
            .status(ErrorCode.INVALID_TYPE_VALUE.status)
            .body(errorResponse)
    }

    // 확인 후 저장 사이에 같은 값이 먼저 커밋되는 경합이라 409로 응답함
    // 외래 키, NOT NULL, 길이 초과는 코드 결함이므로 500과 알림을 유지함
    @ExceptionHandler(DataIntegrityViolationException::class)
    fun handleDataIntegrityViolationException(
        e: DataIntegrityViolationException,
        request: HttpServletRequest,
    ): ResponseEntity<ErrorResponse> {
        val uniqueViolation =
            (e.cause as? ConstraintViolationException)
                ?.takeIf { it.kind == ConstraintViolationException.ConstraintKind.UNIQUE }
                ?: return handleException(e, request)
        // 예외 메시지에는 중복된 값과 SQL이 들어 있어 제약 이름만 남김
        logger.warn("Unique constraint violated: ${uniqueViolation.constraintName}")
        val errorResponse =
            ErrorResponse(
                status = ErrorCode.DUPLICATE_RESOURCE.status.value(),
                code = ErrorCode.DUPLICATE_RESOURCE.name,
                message = ErrorCode.DUPLICATE_RESOURCE.message,
            )
        return ResponseEntity
            .status(ErrorCode.DUPLICATE_RESOURCE.status)
            .body(errorResponse)
    }

    @ExceptionHandler(Exception::class)
    fun handleException(
        e: Exception,
        request: HttpServletRequest,
    ): ResponseEntity<ErrorResponse> {
        logger.error("Unexpected exception occurred", e)
        discordWebhookClient?.send(DiscordErrorContext.fromHttp(request, e))
        val errorResponse =
            ErrorResponse(
                status = ErrorCode.INTERNAL_SERVER_ERROR.status.value(),
                code = ErrorCode.INTERNAL_SERVER_ERROR.name,
                message = ErrorCode.INTERNAL_SERVER_ERROR.message,
            )
        return ResponseEntity
            .status(ErrorCode.INTERNAL_SERVER_ERROR.status)
            .body(errorResponse)
    }

    override fun handleMethodArgumentNotValid(
        e: MethodArgumentNotValidException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> {
        logger.warn("Validation exception occurred: ${e.message}")
        val errors =
            e.bindingResult.allErrors.joinToString(", ") { error ->
                val fieldName = (error as? FieldError)?.field ?: "unknown"
                // 타입 변환 실패의 기본 메시지에는 내부 클래스명이 들어 있음
                val errorMessage =
                    if (error.contains(TypeMismatchException::class.java)) {
                        "invalid value"
                    } else {
                        error.defaultMessage ?: "validation failed"
                    }
                "$fieldName: $errorMessage"
            }
        val errorResponse =
            ErrorResponse(
                status = ErrorCode.INVALID_INPUT_VALUE.status.value(),
                code = ErrorCode.INVALID_INPUT_VALUE.name,
                message = ErrorCode.INVALID_INPUT_VALUE.message,
                detail = errors,
            )
        return ResponseEntity
            .status(ErrorCode.INVALID_INPUT_VALUE.status)
            .body(errorResponse)
    }

    override fun handleExceptionInternal(
        e: Exception,
        body: Any?,
        headers: HttpHeaders,
        statusCode: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> {
        if (statusCode.is5xxServerError) {
            logger.error("Spring MVC exception occurred: ${e.javaClass.simpleName}", e)
            (request as? ServletWebRequest)?.let {
                discordWebhookClient?.send(DiscordErrorContext.fromHttp(it.request, e))
            }
        } else {
            logger.warn("Spring MVC exception occurred: ${e.javaClass.simpleName} - ${e.message}")
        }
        val code = (statusCode as? HttpStatus)?.name ?: statusCode.value().toString()
        val errorResponse =
            ErrorResponse(
                status = statusCode.value(),
                code = code,
                message = (statusCode as? HttpStatus)?.reasonPhrase ?: "Request processing failed",
                detail = (e as? HttpMessageNotReadableException)?.let { describeUnreadableBody(it) },
            )
        return ResponseEntity
            .status(statusCode)
            .headers(headers)
            .body(errorResponse)
    }

    // 예외 메시지에는 DTO 클래스명이 들어 있어 필드 경로만 꺼냄
    private fun describeUnreadableBody(e: HttpMessageNotReadableException): String {
        val cause = e.cause as? DatabindException
        val field =
            cause
                ?.path
                ?.joinToString("") { reference -> reference.propertyName?.let { ".$it" } ?: "[${reference.index}]" }
                ?.removePrefix(".")
        return when {
            field.isNullOrEmpty() -> "Malformed JSON request"
            cause is InvalidNullException -> "$field: required"
            else -> "$field: invalid value"
        }
    }
}

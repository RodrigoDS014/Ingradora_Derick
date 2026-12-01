package mx.edu.utez.wallet.server

import mx.edu.utez.wallet.core.ApiError
import mx.edu.utez.wallet.core.WalletException
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.ErrorResponse
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

/** Todas las respuestas de error usan el formato {"code": "...", "message": "..."}. */
@RestControllerAdvice
class ErrorHandler {
    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(WalletException::class)
    fun wallet(cause: WalletException): ResponseEntity<ApiError> = error(cause.statusCode, cause.code, cause.message)

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun unreadable(cause: HttpMessageNotReadableException) = error(400, "INVALID_JSON", "Revisa el formato de la solicitud")

    @ExceptionHandler(Exception::class)
    fun unexpected(cause: Exception): ResponseEntity<ApiError> {
        // Rutas inexistentes, métodos no permitidos, etc. conservan su código HTTP.
        if (cause is ErrorResponse) return error(cause.statusCode.value(), "HTTP_ERROR", "La solicitud no es válida")
        log.error("No se pudo completar la operación", cause)
        return error(500, "INTERNAL_ERROR", "No se pudo completar la operación. Reintenta con el mismo identificador")
    }

    private fun error(status: Int, code: String, message: String) = ResponseEntity.status(status).body(ApiError(code, message))
}

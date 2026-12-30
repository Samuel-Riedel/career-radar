package com.careerradar.api;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.careerradar.servicio.Conflicto;
import com.careerradar.servicio.CredencialesIncorrectas;
import com.careerradar.servicio.DemasiadosIntentos;
import com.careerradar.servicio.NoEncontrado;
import com.careerradar.servicio.PeticionInvalida;

import jakarta.validation.ConstraintViolationException;

/** Convierte los errores en respuestas JSON estándar (RFC 9457, "problem+json"). */
@RestControllerAdvice
public class ManejoErrores extends ResponseEntityExceptionHandler {

    @ExceptionHandler(NoEncontrado.class)
    ProblemDetail noEncontrado(NoEncontrado e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(Conflicto.class)
    ProblemDetail conflicto(Conflicto e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(PeticionInvalida.class)
    ProblemDetail invalida(PeticionInvalida e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(CredencialesIncorrectas.class)
    ProblemDetail credenciales(CredencialesIncorrectas e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage());
    }

    @ExceptionHandler(DemasiadosIntentos.class)
    ResponseEntity<ProblemDetail> demasiadosIntentos(DemasiadosIntentos e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.espera().toSeconds()))
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.getMessage()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ProblemDetail parametros(ConstraintViolationException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** Una restricción de la base de datos lo ha impedido (último cinturón de seguridad). */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail integridad(DataIntegrityViolationException e) {
        String causa = e.getMostSpecificCause().getMessage();
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "La base de datos lo ha rechazado: " + causa);
    }
}

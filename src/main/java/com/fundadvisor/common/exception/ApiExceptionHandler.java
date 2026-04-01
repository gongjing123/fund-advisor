//package com.fundadvisor.common.exception;
//
//import com.fundadvisor.common.dto.DetailResponse;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.http.HttpStatus;
//import org.springframework.http.ResponseEntity;
//import org.springframework.security.authentication.BadCredentialsException;
//import org.springframework.web.bind.MethodArgumentNotValidException;
//import org.springframework.web.bind.annotation.ExceptionHandler;
//import org.springframework.web.bind.annotation.RestControllerAdvice;
//
//import javax.servlet.http.HttpServletRequest;
//
//@RestControllerAdvice
//public class ApiExceptionHandler {
//    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
//
//    @ExceptionHandler(IllegalArgumentException.class)
//    public ResponseEntity<DetailResponse> handleIllegalArgument(IllegalArgumentException exception,
//                                                                HttpServletRequest request) {
//        log.warn("Request failed: method={}, uri={}, type=IllegalArgumentException, message={}",
//                request.getMethod(), request.getRequestURI(), exception.getMessage());
//        return ResponseEntity.badRequest().body(new DetailResponse(exception.getMessage()));
//    }
//
//    @ExceptionHandler(BadCredentialsException.class)
//    public ResponseEntity<DetailResponse> handleBadCredentials(BadCredentialsException exception,
//                                                               HttpServletRequest request) {
//        log.warn("Request failed: method={}, uri={}, type=BadCredentialsException, message={}",
//                request.getMethod(), request.getRequestURI(), exception.getMessage());
//        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new DetailResponse(exception.getMessage()));
//    }
//
//    @ExceptionHandler(NotFoundException.class)
//    public ResponseEntity<DetailResponse> handleNotFound(NotFoundException exception,
//                                                         HttpServletRequest request) {
//        log.warn("Request failed: method={}, uri={}, type=NotFoundException, message={}",
//                request.getMethod(), request.getRequestURI(), exception.getMessage());
//        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new DetailResponse(exception.getMessage()));
//    }
//
//    @ExceptionHandler(MethodArgumentNotValidException.class)
//    public ResponseEntity<DetailResponse> handleValidation(MethodArgumentNotValidException exception,
//                                                           HttpServletRequest request) {
//        String message = exception.getBindingResult().getFieldErrors().isEmpty()
//                ? "Validation error"
//                : exception.getBindingResult().getFieldErrors().get(0).getDefaultMessage();
//        log.warn("Request failed: method={}, uri={}, type=MethodArgumentNotValidException, message={}",
//                request.getMethod(), request.getRequestURI(), message);
//        return ResponseEntity.badRequest().body(new DetailResponse(message));
//    }
//
//    @ExceptionHandler(Exception.class)
//    public ResponseEntity<DetailResponse> handleGeneric(Exception exception, HttpServletRequest request) {
//        log.error("Request failed: method={}, uri={}, type={}",
//                request.getMethod(), request.getRequestURI(), exception.getClass().getSimpleName(), exception);
//        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new DetailResponse(exception.getMessage() == null ? "Internal server error" : exception.getMessage()));
//    }
//}

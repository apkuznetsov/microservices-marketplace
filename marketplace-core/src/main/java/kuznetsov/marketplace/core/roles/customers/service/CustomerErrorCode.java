package kuznetsov.marketplace.core.roles.customers.service;

import kuznetsov.marketplace.core.exception.ServiceErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum CustomerErrorCode implements ServiceErrorCode {

    CUSTOMER_NOT_FOUND(
            "Customer Not Found",
            "The specified customer is not found in the system.",
            HttpStatus.NOT_FOUND);

    private final String name;
    private final String message;
    private final HttpStatus httpStatus;

    @Override
    public HttpStatus getStatus() {
        return httpStatus;
    }

}

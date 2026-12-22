package kuznetsov.marketplace.core.roles.customers.service;

import kuznetsov.marketplace.core.exception.ServiceException;
import kuznetsov.marketplace.core.keycloak.KeycloakAdminClient;
import kuznetsov.marketplace.core.roles.customers.domain.Customer;
import kuznetsov.marketplace.core.roles.customers.dto.CustomerDto;
import kuznetsov.marketplace.core.roles.customers.repos.CustomerRepo;
import kuznetsov.marketplace.core.users.domain.Role;
import kuznetsov.marketplace.core.users.dto.UserDto;
import kuznetsov.marketplace.core.users.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import static kuznetsov.marketplace.core.roles.customers.service.CustomerErrorCode.CUSTOMER_NOT_FOUND;

@Service
@RequiredArgsConstructor
public class CustomerServiceImpl implements CustomerService {

    private final CustomerProperties props;
    private final CustomerMapper mapper;
    private final CustomerValidator validator;
    private final CustomerRepo repo;

    private final UserService userService;
    private final KeycloakAdminClient keycloakAdminClient;

    @Override
    public UserDto registerCustomer(String email, String password) {
        keycloakAdminClient.createUserWithRole(email, password, "CUSTOMER");

        UserDto customerAsUser = userService
                .registerUser(email, Role.CUSTOMER);

        Customer customer = mapper.toCustomer(customerAsUser);
        repo.saveAndFlush(customer);

        return customerAsUser;
    }

    @Override
    public CustomerDto getCustomerById(long customerId) {
        Customer foundCustomer = repo
                .findById(customerId)
                .orElseThrow(() -> new ServiceException(CUSTOMER_NOT_FOUND));

        return mapper.toCustomerDto(foundCustomer);
    }

    @Override
    public CustomerDto updateCustomerById(long customerId, CustomerDto customerDto) {
        validator.validateCustomerOrThrow(props, customerDto);

        Customer existingCustomer = repo
                .findById(customerId)
                .orElseThrow(() -> new ServiceException(CUSTOMER_NOT_FOUND));

        existingCustomer.setName(customerDto.getName());
        existingCustomer.setAddress(customerDto.getAddress());
        existingCustomer.setCountry(customerDto.getCountry());
        existingCustomer.setPublicEmail(customerDto.getEmail());
        Customer updatedCustomer = repo.saveAndFlush(existingCustomer);

        return mapper.toCustomerDto(updatedCustomer);
    }

}

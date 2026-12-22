package kuznetsov.marketplace.core.users.service;

import kuznetsov.marketplace.core.users.domain.Role;
import kuznetsov.marketplace.core.users.dto.UserDto;
import org.jetbrains.annotations.NotNull;

public interface UserService {

    @NotNull UserDto registerUser(@NotNull String email, @NotNull Role role);

    UserDto getUserByEmailOrNull(@NotNull String email);

}

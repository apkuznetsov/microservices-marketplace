package kuznetsov.marketplace.core.users.service;

import kuznetsov.marketplace.core.exception.ServiceException;
import kuznetsov.marketplace.core.users.domain.Role;
import kuznetsov.marketplace.core.users.domain.User;
import kuznetsov.marketplace.core.users.dto.UserDto;
import kuznetsov.marketplace.core.users.repos.UserRepo;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserMapper mapper;
    private final UserRepo repo;

    @Override
    public @NotNull UserDto registerUser(@NotNull String email, @NotNull Role role) {
        User foundUser = repo
                .findByEmail(email)
                .orElse(null);
        if (foundUser != null) {
            throw new ServiceException(UserErrorCode.USER_ALREADY_EXISTS);
        }

        User newUser = mapper.toUser(email, role);
        User savedUser = repo.saveAndFlush(newUser);

        return mapper.toUserDto(savedUser);
    }

    @Override
    public UserDto getUserByEmailOrNull(@NotNull String email) {
        User foundUser = repo
                .findByEmail(email)
                .orElse(null);
        if (foundUser == null) {
            return null;
        }

        return mapper.toUserDto(foundUser);
    }

}

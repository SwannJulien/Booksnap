package net.booksnap.domain.user.service;

import net.booksnap.domain.common.dto.PagedResponse;
import net.booksnap.domain.user.Role;
import net.booksnap.domain.user.UserStatusFilter;
import net.booksnap.domain.user.api.dto.ChangeRoleRequest;
import net.booksnap.domain.user.api.dto.CreateUserRequest;
import net.booksnap.domain.user.api.dto.CreatedUserResponse;
import net.booksnap.domain.user.api.dto.DeactivationPreviewResponse;
import net.booksnap.domain.user.api.dto.UpdateUserRequest;
import net.booksnap.domain.user.api.dto.UserResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface UserService {

    PagedResponse<UserResponse> getUsers(String q, Role role, UserStatusFilter status, Pageable pageable);

    UserResponse getUser(Long id);

    CreatedUserResponse createUser(CreateUserRequest request);

    AccountUpdate updateUser(Long id, UpdateUserRequest request);

    RoleChange changeRole(Long id, ChangeRoleRequest request);

    UserResponse deactivate(Long id);

    UserResponse reactivate(Long id);

    void deleteUser(Long id);

    DeactivationPreviewResponse getDeactivationPreview(Long id);

    List<String> getHouses();
}

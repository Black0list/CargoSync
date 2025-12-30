package com.spring.logitrack.service;

import com.spring.logitrack.dto.user.UserLoginDTO;
import com.spring.logitrack.dto.user.UserCreateDTO;
import com.spring.logitrack.dto.user.UserResponseDTO;
import com.spring.logitrack.entity.User;
import com.spring.logitrack.entity.enums.Role;
import com.spring.logitrack.mapper.UserMapper;
import com.spring.logitrack.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.ws.rs.core.Response;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository repo;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final Keycloak keycloak;

    @Value("${keycloak.realm}")
    private String realm;

    @Transactional
    public void syncUser(String email, String name, List<String> roles) {
        User user = repo.findByEmail(email).orElseGet(() -> {
            User newUser = new User();
            newUser.setEmail(email);
            newUser.setPassword(passwordEncoder.encode("KEYCLOAK_MANAGED_" + UUID.randomUUID()));
            newUser.setActive(true);
            return newUser;
        });

        user.setName(name != null ? name : email);

        if (roles.contains("ADMIN")) {
            user.setRole(Role.ADMIN);
        } else if (roles.contains("WAREHOUSE_MANAGER")) {
            user.setRole(Role.WAREHOUSE_MANAGER);
        } else {
            user.setRole(Role.CLIENT);
        }

        System.out.println("🔄 Syncing user from Keycloak: " + email + " with roles: " + roles);
        repo.save(user);
        System.out.println("✅ User synced: " + email + " (Role: " + user.getRole() + ")");
    }

    @Transactional
    public UserResponseDTO register(UserCreateDTO dto) {
        if (repo.findByEmail(dto.getEmail()).isPresent())
            throw new IllegalArgumentException("Email already in use");

        // 1. Create User in Keycloak
        UserRepresentation kcUser = new UserRepresentation();
        kcUser.setUsername(dto.getEmail());
        kcUser.setEmail(dto.getEmail());
        kcUser.setEnabled(true);
        kcUser.setFirstName(dto.getName());

        CredentialRepresentation cred = new CredentialRepresentation();
        cred.setType(CredentialRepresentation.PASSWORD);
        cred.setValue(dto.getPassword());
        cred.setTemporary(false);
        kcUser.setCredentials(Collections.singletonList(cred));

        Response response = keycloak.realm(realm).users().create(kcUser);
        if (response.getStatus() != 201) {
            throw new RuntimeException("Failed to create user in Keycloak: " + response.getStatusInfo());
        }

        // 2. Assign Role in Keycloak (Default CLIENT)
        String userId = response.getLocation().getPath().replaceAll(".*/([^/]+)$", "$1");
        RoleRepresentation roleRep = keycloak.realm(realm).roles().get("CLIENT").toRepresentation();
        keycloak.realm(realm).users().get(userId).roles().realmLevel().add(Collections.singletonList(roleRep));

        // 3. Save in Local DB
        User user = userMapper.toEntity(dto);
        user.setPassword(passwordEncoder.encode(dto.getPassword()));
        user.setActive(true);
        user.setRole(Role.CLIENT);

        return userMapper.toResponse(repo.save(user));
    }

    @Transactional(readOnly = true)
    public UserResponseDTO login(UserLoginDTO dto) {
        User user = repo.findByEmail(dto.getEmail())
                .orElseThrow(() -> new IllegalArgumentException("Invalid email or password"));

        if (!passwordEncoder.matches(dto.getPassword(), user.getPassword())) {
            throw new IllegalArgumentException("Invalid email or password");
        }

        return userMapper.toResponse(user);
    }

    public UserResponseDTO update(Long id, UserCreateDTO dto) {
        User u = repo.findById(id).orElseThrow(() -> new IllegalArgumentException("User not found"));
        if (dto.getEmail() != null && !dto.getEmail().equalsIgnoreCase(u.getEmail())
                && repo.existsByEmail(dto.getEmail())) {
            throw new IllegalArgumentException("Email already exists");
        }
        userMapper.patch(u, dto);
        u = repo.save(u);
        return userMapper.toResponse(u);
    }

    @Transactional(readOnly = true)
    public List<UserResponseDTO> list() {
        List<User> users = repo.findAll();
        return users.stream().map(userMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public UserResponseDTO get(Long id) {
        User u = repo.findById(id).orElseThrow(() -> new IllegalArgumentException("User not found"));
        return userMapper.toResponse(u);
    }

    public void delete(Long id, boolean hard) {
        User u = repo.findById(id).orElseThrow(() -> new IllegalArgumentException("User not found"));
        if (hard) {
            repo.delete(u);
        } else {
            u.setActive(false);
            repo.save(u);
        }
    }
}

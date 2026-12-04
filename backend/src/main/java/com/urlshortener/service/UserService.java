package com.urlshortener.service;

import com.urlshortener.entity.User;
import com.urlshortener.repository.UserRepository;

import org.springframework.http.HttpStatus;

import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {

        this.userRepository = userRepository;
    }

    public User registerUser(String email) {

        String normalizedEmail = normalizeEmail(email);

        if (userRepository.existsByEmail(normalizedEmail)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Account already exists. Please sign in."
            );
        }

        User user = new User(normalizedEmail);

        return userRepository.saveAndFlush(user);
    }

    public User getUserForSignin(String email) {

        String normalizedEmail = normalizeEmail(email);

        User user = userRepository
                .findByEmail(normalizedEmail)
                .orElseThrow(() ->

                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Account does not exist. Please sign up."
                        )
                );

        checkAccountStatus(user);

        return user;
    }

    public User getUserById(Long id) {

        User user = userRepository.findById(id)

                .orElseThrow(() ->

                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "User not found"
                        )
                );

        checkAccountStatus(user);

        return user;
    }

    private void checkAccountStatus(User user) {

        if (!"ACTIVE".equals(user.getStatus())) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "This account is unavailable"
            );
        }
    }

    private String normalizeEmail(String email) {

        return email.trim()
                .toLowerCase(Locale.ROOT);
    }
}
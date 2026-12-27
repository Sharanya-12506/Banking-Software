package com.example.demo.repository;

import com.example.demo.entity.AuthUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AuthUserRepository extends JpaRepository<AuthUser, Long> {

    boolean existsByUsrUsername(String usrUsername);

    Optional<AuthUser> findByUsrUsername(String usrUsername);

    boolean existsByUsrEmail(String usrEmail);

    boolean existsByUsrEmailIgnoreCase(String usrEmail);

    boolean existsByUsrPhone(String usrPhone);

    // Usernames are not case sensitive: these are what sign-in and registration use.
    boolean existsByUsrUsernameIgnoreCase(String usrUsername);

    Optional<AuthUser> findFirstByUsrUsernameIgnoreCase(String usrUsername);

    /** Logins registered with this email, closed ones included (callers filter on status). */
    java.util.List<AuthUser> findByUsrEmailIgnoreCase(String usrEmail);

    java.util.List<AuthUser> findByUsrPhone(String usrPhone);

    /** CUSTOMER logins whose username contains {@code part}, for the officer's "link an existing login" search. */
    java.util.List<AuthUser> findTop25ByUsrRoleAndUsrUsernameContainingIgnoreCaseOrderByUsrUsername(String usrRole, String part);

    // Used by AdminInitializer to decide whether the one-time ADMIN
    // bootstrap needs to run.
    boolean existsByUsrRole(String usrRole);
}

package com.proofly.repository;

import com.proofly.entity.Role;
import com.proofly.entity.User;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    /** Uniqueness check that ignores the row being updated. */
    boolean existsByEmailAndIdNot(String email, Long id);

    boolean existsByRole(Role role);

    /** Active users who may review, for the approval assignment picker. */
    List<User> findByActiveTrueAndRoleInOrderByFullNameAsc(Collection<Role> roles);

    @Query("""
            SELECT u FROM User u
            WHERE (:search IS NULL
                   OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(u.email)    LIKE LOWER(CONCAT('%', :search, '%')))
              AND (:role IS NULL OR u.role = :role)
              AND (:active IS NULL OR u.active = :active)
            """)
    Page<User> search(@Param("search") String search,
                      @Param("role") Role role,
                      @Param("active") Boolean active,
                      Pageable pageable);
}

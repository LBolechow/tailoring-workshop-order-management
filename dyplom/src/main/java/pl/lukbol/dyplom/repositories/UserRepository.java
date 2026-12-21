package pl.lukbol.dyplom.repositories;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import pl.lukbol.dyplom.classes.User;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :employeeId")
    Optional<User> findByIdForScheduling(@Param("employeeId") Long employeeId);

    User findByEmail(String email);

    Optional<User> findOptionalByEmail(String email);

    @EntityGraph(attributePaths = "role")
    List<User> findAll();

    @EntityGraph(attributePaths = "role")
    List<User> findByNameContainingIgnoreCase(String name);

    @EntityGraph(attributePaths = "role")
    List<User> findByEmailContainingIgnoreCase(String email);

    @EntityGraph(attributePaths = "role")
    List<User> findByRole_NameContainingIgnoreCase(String roleName);

    User findByName(String name);
    List<User> findByNameIgnoreCase(String name);

    List<User> findAllByNameNot(String employeeNameOnOrder);

    @EntityGraph(attributePaths = "role")
    List<User> findUsersByRole_NameIn(Collection<String> roleNames);
    @EntityGraph(attributePaths = "role")
    List<User> findByIdIn(List<Long> ids);
}
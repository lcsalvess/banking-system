package com.lcsalvess.dovaryn.repository;

import com.lcsalvess.dovaryn.entity.client.Client;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

/**
 * Provides persistence operations and queries for clients.
 */
public interface ClientRepository extends JpaRepository<Client, Long> {

  /**
   * Checks whether a client with the specified CPF already exists.
   *
   * @param cpf the CPF to check
   * @return {@code true} if a client with the CPF exists; {@code false} otherwise
   */
  boolean existsByCpf(String cpf);

  /**
   * Retrieves clients whose names contain the specified text,
   * ignoring case differences.
   *
   * @param name     the text to search for in client names
   * @param pageable the pagination and sorting configuration
   * @return a page containing the matching clients
   */
  Page<Client> findByNameContainingIgnoreCase(
      String name,
      Pageable pageable
  );

  /**
   * Retrieves and pessimistically locks a client for account creation.
   *
   * <p>Must be called within an active transaction.
   *
   * @param id the identifier of the client
   * @return the locked client, if found
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Client> findWithLockById(Long id);
}

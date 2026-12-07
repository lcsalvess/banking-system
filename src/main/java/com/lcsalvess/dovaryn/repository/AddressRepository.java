package com.lcsalvess.dovaryn.repository;

import com.lcsalvess.dovaryn.entity.address.Address;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Provides persistence operations for client addresses.
 */
public interface AddressRepository extends JpaRepository<Address, Long> {
}

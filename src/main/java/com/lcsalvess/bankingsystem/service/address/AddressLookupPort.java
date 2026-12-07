package com.lcsalvess.bankingsystem.service.address;

/**
 * Defines the application's contract for retrieving normalized address information.
 */
@FunctionalInterface
public interface AddressLookupPort {

  /**
   * Retrieves address information using a postal code.
   *
   * @param postalCode postal code used to search for address information
   * @return normalized address data
   */
  AddressData findByPostalCode(String postalCode);
}

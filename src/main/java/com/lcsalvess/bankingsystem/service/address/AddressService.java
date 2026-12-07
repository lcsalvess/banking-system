package com.lcsalvess.bankingsystem.service.address;

import com.lcsalvess.bankingsystem.dto.request.address.AddressRequestDto;
import com.lcsalvess.bankingsystem.entity.address.Address;
import org.springframework.stereotype.Service;

/**
 * Coordinates address creation and postal code lookups through an application-defined port.
 */
@Service
public class AddressService {

  private final AddressLookupPort addressLookupPort;

  public AddressService(AddressLookupPort addressLookupPort) {
    this.addressLookupPort = addressLookupPort;
  }

  /**
   * Creates an address using postal code data and the additional information provided.
   *
   * @param dto address request containing the postal code, street number, and complement
   * @return the created address
   */
  public Address createFromPostalCode(AddressRequestDto dto) {
    AddressData addressData = findAddressByPostalCode(dto.postalCode());

    return new Address(
        addressData.streetName(),
        dto.streetNumber(),
        dto.complement(),
        addressData.neighborhood(),
        addressData.city(),
        addressData.state(),
        addressData.postalCode()
    );
  }

  /**
   * Retrieves normalized address information using a postal code.
   *
   * @param postalCode postal code used to search for address information
   * @return address data obtained from the application lookup port
   */
  public AddressData findAddressByPostalCode(String postalCode) {
    return addressLookupPort.findByPostalCode(postalCode);
  }
}

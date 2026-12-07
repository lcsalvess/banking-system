package com.lcsalvess.bankingsystem.external.address;

import com.lcsalvess.bankingsystem.entity.address.State;
import com.lcsalvess.bankingsystem.exception.address.AddressProviderUnavailableException;
import com.lcsalvess.bankingsystem.exception.address.PostalCodeNotFoundException;
import com.lcsalvess.bankingsystem.exception.messages.ApiErrorMessages;
import com.lcsalvess.bankingsystem.external.address.dto.AddressLookupResponse;
import com.lcsalvess.bankingsystem.service.address.AddressData;
import com.lcsalvess.bankingsystem.service.address.AddressLookupPort;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Adapts external address providers to the application's address lookup port.
 *
 * <p>Coordinates provider fallback, records lookup metrics, and maps validated
 * provider responses to the application's address data representation.
 */
@Component
public class AddressLookupAdapter implements AddressLookupPort {

  private static final Logger log =
      LoggerFactory.getLogger(AddressLookupAdapter.class);

  private final List<AddressProvider> providers;
  private final Timer addressLookupTimer;
  private final Map<AddressProvider, Timer> providerTimers;

  public AddressLookupAdapter(
      List<AddressProvider> providers,
      MeterRegistry meterRegistry
  ) {
    this.providers = List.copyOf(providers);

    this.addressLookupTimer = Timer.builder("address.lookup")
        .description("Total address lookup duration")
        .register(meterRegistry);

    this.providerTimers = this.providers.stream()
        .collect(Collectors.toMap(
            Function.identity(),
            provider -> Timer.builder("address.provider.lookup")
                .description("Address lookup duration by provider")
                .tag("provider", provider.getClass().getSimpleName())
                .register(meterRegistry)
        ));
  }

  /**
   * Retrieves normalized address information using the configured providers.
   *
   * <p>Returns the first successful response. If all providers fail or cannot
   * find the postal code, the corresponding exception is propagated.
   *
   * @param postalCode postal code used to search for address information
   * @return normalized address information retrieved from a provider
   * @throws AddressProviderUnavailableException if no available provider can complete the lookup
   * @throws PostalCodeNotFoundException         if no provider finds the requested postal code
   */
  @Override
  public AddressData findByPostalCode(String postalCode) {
    return addressLookupTimer.record(
        () -> toAddressData(findAddress(postalCode))
    );
  }

  private AddressLookupResponse findAddress(String postalCode) {
    Throwable lastFailureCause = null;

    for (AddressProvider provider : providers) {
      try {
        Timer timer = providerTimers.get(provider);

        return timer.record(
            () -> provider.findByPostalCode(postalCode)
        );

      } catch (AddressProviderUnavailableException ex) {
        log.warn(
            "Address provider unavailable: provider={}",
            provider.getClass().getSimpleName()
        );

        lastFailureCause = ex;

      } catch (PostalCodeNotFoundException ex) {
        log.debug(
            "Postal code not found in provider: provider={}",
            provider.getClass().getSimpleName()
        );
      }
    }

    if (lastFailureCause != null) {
      throw new AddressProviderUnavailableException(
          ApiErrorMessages.ADDRESS_PROVIDER_UNAVAILABLE,
          lastFailureCause
      );
    }

    throw new PostalCodeNotFoundException(
        ApiErrorMessages.POSTAL_CODE_NOT_FOUND
    );
  }

  private AddressData toAddressData(AddressLookupResponse response) {
    return new AddressData(
        response.streetName(),
        response.neighborhood(),
        response.city(),
        State.valueOf(response.state()),
        response.postalCode()
    );
  }
}

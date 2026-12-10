package com.lcsalvess.dovaryn.service.client;

import com.lcsalvess.dovaryn.entity.client.Client;
import com.lcsalvess.dovaryn.event.client.ClientOperationEvent;
import com.lcsalvess.dovaryn.event.client.ClientOperationType;
import com.lcsalvess.dovaryn.exception.client.ClientNotFoundException;
import com.lcsalvess.dovaryn.repository.ClientRepository;
import com.lcsalvess.dovaryn.service.client.ClientUpdateData.AddressUpdateData;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages client persistence operations and publishes events after changes.
 *
 * <p>Measures client creation and update execution time using Micrometer timers.
 */
@Service
public class ClientPersistenceService {

  private final ClientRepository clientRepository;
  private final ApplicationEventPublisher eventPublisher;
  private final Timer createTimer;
  private final Timer updateTimer;

  public ClientPersistenceService(
      ClientRepository clientRepository,
      ApplicationEventPublisher eventPublisher,
      MeterRegistry meterRegistry
  ) {
    this.clientRepository = clientRepository;
    this.eventPublisher = eventPublisher;
    this.createTimer = Timer.builder("client.persistence.create")
        .description(
            "Time spent persisting a client within the transaction "
                + "(excluding commit time)"
        )
        .register(meterRegistry);
    this.updateTimer = Timer.builder("client.persistence.update")
        .description("Time spent updating a client within the transaction (excluding commit time)")
        .register(meterRegistry);
  }

  /**
   * Retrieves and pessimistically locks a client for account creation.
   *
   * <p>Requires an existing transaction.
   *
   * @param id the identifier of the client
   * @return the locked client entity
   * @throws ClientNotFoundException if the client does not exist
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public Client findEntityByIdForUpdate(Long id) {
    return clientRepository.findWithLockById(id)
        .orElseThrow(ClientNotFoundException::new);
  }

  /**
   * Persists a new client and publishes a creation event within the transaction.
   *
   * @param client  the client to persist
   * @param actorId the identifier of the actor responsible for the operation
   * @return the persisted client
   */
  @Transactional
  public Client create(
      Client client,
      String actorId
  ) {
    return createTimer.record(() -> {
      Client savedClient = clientRepository.save(client);

      publishClientOperationEvent(
          savedClient,
          ClientOperationType.CREATED,
          actorId
      );

      return savedClient;
    });
  }

  /**
   * Updates an existing client's personal, contact, and address information.
   *
   * <p>
   * Only the supplied address data is applied when an address update is present.
   * Publishes an update event within the transaction.
   *
   * @param id      the identifier of the client to update
   * @param data    the data containing the client fields to update
   * @param actorId the identifier of the actor responsible for the operation
   * @return the updated client
   * @throws ClientNotFoundException if no client exists with the supplied identifier
   */
  @Transactional
  public Client update(
      Long id,
      ClientUpdateData data,
      String actorId
  ) {
    return updateTimer.record(() -> {
      Client client = clientRepository.findById(id)
          .orElseThrow(ClientNotFoundException::new);

      client.update(
          data.name(),
          data.email(),
          data.phoneNumber()
      );

      AddressUpdateData address = data.address();

      if (address != null) {
        client.getAddress().updateFrom(
            address.addressData().streetName(),
            address.streetNumber(),
            address.complement(),
            address.addressData().neighborhood(),
            address.addressData().city(),
            address.addressData().state(),
            address.addressData().postalCode()
        );
      }

      Client updatedClient = clientRepository.save(client);

      publishClientOperationEvent(
          updatedClient,
          ClientOperationType.UPDATED,
          actorId
      );

      return updatedClient;
    });
  }

  private void publishClientOperationEvent(
      Client client,
      ClientOperationType operationType,
      String actorId
  ) {
    eventPublisher.publishEvent(
        new ClientOperationEvent(
            operationType,
            client.getId(),
            actorId
        )
    );
  }
}

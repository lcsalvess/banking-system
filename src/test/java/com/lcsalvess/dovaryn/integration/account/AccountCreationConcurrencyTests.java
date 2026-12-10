package com.lcsalvess.dovaryn.integration.account;

import static com.lcsalvess.dovaryn.testsupport.ClientTestFactory.clientBuilder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lcsalvess.dovaryn.dto.request.account.AccountRequestDto;
import com.lcsalvess.dovaryn.entity.account.Account;
import com.lcsalvess.dovaryn.entity.account.AccountStatus;
import com.lcsalvess.dovaryn.entity.account.AccountType;
import com.lcsalvess.dovaryn.entity.client.Client;
import com.lcsalvess.dovaryn.entity.user.User;
import com.lcsalvess.dovaryn.exception.account.AccountAlreadyExistsException;
import com.lcsalvess.dovaryn.repository.AccountRepository;
import com.lcsalvess.dovaryn.repository.ClientRepository;
import com.lcsalvess.dovaryn.repository.UserRepository;
import com.lcsalvess.dovaryn.repository.specification.AccountSpecifications;
import com.lcsalvess.dovaryn.service.account.AccountService;
import com.lcsalvess.dovaryn.service.account.generator.AccountNumberGenerator;
import com.lcsalvess.dovaryn.service.security.CurrentUserService;
import com.lcsalvess.dovaryn.testsupport.UserTestFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Verifies concurrent account creation against the real test database.
 *
 * <p>This class intentionally does not use {@code @Transactional}:
 * concurrent requests must execute in independent transactions.
 */
@ActiveProfiles("test")
@SpringBootTest
@DisplayName("Account creation concurrency integration tests")
class AccountCreationConcurrencyTests {

  private static final int THREAD_COUNT = 2;
  private static final int TIMEOUT_SECONDS = 30;

  @Autowired
  private AccountService accountService;

  @Autowired
  private AccountRepository accountRepository;

  @Autowired
  private ClientRepository clientRepository;

  @Autowired
  private UserRepository userRepository;

  @MockitoSpyBean
  private AccountNumberGenerator accountNumberGenerator;

  @MockitoBean
  private CurrentUserService currentUserService;

  private Long createdClientId;

  private Long createdUserId;

  @BeforeEach
  void setUp() {
    User testUser = userRepository.saveAndFlush(
        UserTestFactory.userBuilder("acctest").build()
    );

    createdUserId = testUser.getId();

    when(currentUserService.getCurrentUser()).thenReturn(testUser);
  }

  @AfterEach
  void tearDown() {
    if (createdClientId != null) {
      List<Account> accounts = accountRepository.findAll(
          AccountSpecifications.byClientAndFilters(
              createdClientId,
              null,
              null
          )
      );

      accountRepository.deleteAll(accounts);
      clientRepository.deleteById(createdClientId);
    }

    if (createdUserId != null) {
      userRepository.deleteById(createdUserId);
    }
  }

  @ParameterizedTest(name = "Should serialize concurrent {0} account creations")
  @EnumSource(AccountType.class)
  @DisplayName("Should allow only one concurrent account creation per type")
  void shouldAllowOnlyOneConcurrentAccountCreation(AccountType type)
      throws Exception {

    Client client = clientRepository.saveAndFlush(
        clientBuilder("account-create-concurrency").build()
    );

    createdClientId = client.getId();

    AccountRequestDto request = new AccountRequestDto(
        client.getId(),
        type
    );

    List<Boolean> results = runConcurrently(List.of(
        createAccount(request),
        createAccount(request)
    ));

    assertEquals(
        1L,
        countSucceeded(results),
        "Exactly one account creation should succeed."
    );

    assertEquals(
        1L,
        countRejected(results),
        "The other creation should be rejected as a duplicate."
    );

    verify(accountNumberGenerator, times(1)).generate();

    List<Account> activeAccounts = accountRepository.findAll(
        AccountSpecifications.byClientAndFilters(
            client.getId(),
            type,
            AccountStatus.ACTIVE
        )
    );

    assertEquals(
        1,
        activeAccounts.size(),
        "The client should have exactly one active account of this type."
    );

    Account createdAccount = activeAccounts.getFirst();

    assertEquals(type, createdAccount.getType());
    assertEquals(AccountStatus.ACTIVE, createdAccount.getStatus());

    assertTrue(
        accountRepository.existsByClientIdAndTypeAndStatus(
            client.getId(),
            type,
            AccountStatus.ACTIVE
        )
    );
  }

  private Callable<Boolean> createAccount(AccountRequestDto request) {
    return () -> {
      try {
        accountService.create(request);
        return true;
      } catch (AccountAlreadyExistsException ignored) {
        return false;
      }
    };
  }

  /**
   * Starts all tasks together and propagates unexpected failures through
   * Future.get(), so database and transaction errors fail the test.
   *
   * @param tasks tasks to execute concurrently
   * @return the result of each task
   * @throws Exception if a task fails or does not finish within the timeout
   */
  private List<Boolean> runConcurrently(List<Callable<Boolean>> tasks)
      throws Exception {

    final ExecutorService executor =
        Executors.newFixedThreadPool(THREAD_COUNT);

    final CountDownLatch ready = new CountDownLatch(THREAD_COUNT);
    final CountDownLatch start = new CountDownLatch(1);

    try {
      final List<Future<Boolean>> futures = tasks.stream()
          .map(task -> executor.submit(() -> {
            ready.countDown();
            start.await();
            return task.call();
          }))
          .toList();

      assertTrue(
          ready.await(TIMEOUT_SECONDS, TimeUnit.SECONDS),
          "Threads did not become ready in time."
      );

      start.countDown();

      List<Boolean> results = new ArrayList<>();

      for (Future<Boolean> future : futures) {
        results.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
      }

      return results;

    } finally {
      start.countDown();
      executor.shutdownNow();
    }
  }

  private long countSucceeded(List<Boolean> results) {
    return results.stream()
        .filter(Boolean::booleanValue)
        .count();
  }

  private long countRejected(List<Boolean> results) {
    return results.stream()
        .filter(result -> !result)
        .count();
  }
}

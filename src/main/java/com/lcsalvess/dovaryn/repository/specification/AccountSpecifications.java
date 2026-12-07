package com.lcsalvess.dovaryn.repository.specification;

import com.lcsalvess.dovaryn.entity.account.Account;
import com.lcsalvess.dovaryn.entity.account.AccountStatus;
import com.lcsalvess.dovaryn.entity.account.AccountType;
import org.springframework.data.jpa.domain.Specification;

/**
 * Provides reusable JPA specifications for filtering bank accounts.
 */
public final class AccountSpecifications {

  private AccountSpecifications() {
  }

  /**
   * Accounts that belong to the given client, optionally narrowed by type
   * and status. A null filter is ignored.
   *
   * @param clientId identifier of the client
   * @param type optional account type filter
   * @param status optional account status filter
   * @return a specification matching the provided criteria
   */
  public static Specification<Account> byClientAndFilters(
      Long clientId,
      AccountType type,
      AccountStatus status
  ) {
    return (root, query, cb) -> cb.and(
        cb.equal(root.get("client").get("id"), clientId),
        type == null
            ? cb.conjunction()
            : cb.equal(root.get("type"), type),
        status == null
            ? cb.conjunction()
            : cb.equal(root.get("status"), status)
    );
  }
}

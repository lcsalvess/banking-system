package com.lcsalvess.bankingsystem.controller.transaction;

import com.lcsalvess.bankingsystem.dto.response.transaction.TransactionResponseDto;
import com.lcsalvess.bankingsystem.entity.transaction.TransactionType;
import com.lcsalvess.bankingsystem.service.transaction.query.TransactionPageResult;
import com.lcsalvess.bankingsystem.service.transaction.query.TransactionQueryService;
import com.lcsalvess.bankingsystem.util.pagination.SortWhitelist;
import com.lcsalvess.bankingsystem.util.pagination.SortableBy;
import com.lcsalvess.bankingsystem.validation.account.digit.ValidAccountDigit;
import com.lcsalvess.bankingsystem.validation.account.number.ValidAccountNumber;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.Set;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller responsible for retrieving paginated transaction history
 * associated with bank accounts.
 */
@Tag(
    name = "Transactions",
    description = "Deposits, withdrawals, transfers and transaction history."
)
@Validated
@RestController
@RequestMapping("/api/v1/accounts/{accountNumber}/transactions")
public class AccountTransactionController {

  private static final String SNAPSHOT_HEADER = "X-Transaction-Snapshot";

  private static final String SORTABLE = "createdAt,id,type,amount";

  private static final Set<String> SORTABLE_PROPERTIES =
      Set.of(SORTABLE.split(","));

  private final TransactionQueryService transactionQueryService;

  public AccountTransactionController(
      TransactionQueryService transactionQueryService
  ) {
    this.transactionQueryService = transactionQueryService;
  }

  /**
   * Retrieves paginated transactions for an account with optional filters
   * and snapshot-based pagination consistency.
   *
   * @param accountNumber the account number
   * @param digit the account verification digit
   * @param type the optional transaction type filter
   * @param startDate the optional inclusive start date
   * @param endDate the optional inclusive end date
   * @param pageable pagination and sorting parameters
   * @param snapshotToken the optional token used to preserve the original result set
   * @return a response containing the transaction page and snapshot token
   */
  @Operation(
      summary = "Retrieve transactions by account",
      description =
          "Retrieves transactions for the specified account, "
              + "with pagination and optional filters."
  )
  @SortableBy(
      value = SORTABLE,
      defaultSort = "createdAt,DESC;id,DESC"
  )
  @ApiResponses({
      @ApiResponse(
          responseCode = "200",
          description = "Transactions retrieved successfully",
          headers = @Header(
              name = SNAPSHOT_HEADER,
              description = "Snapshot token to reuse when navigating transaction pages.",
              schema = @Schema(type = "string")
          )
      ),
      @ApiResponse(
          responseCode = "400",
          description = "Invalid request parameters or account identifiers"
      ),
      @ApiResponse(
          responseCode = "404",
          description = "Account not found"
      )
  })
  @PreAuthorize("hasRole('EMPLOYEE')")
  @GetMapping
  public ResponseEntity<Page<TransactionResponseDto>> findByAccountNumber(
      @Parameter(
          description = "Account number",
          example = "12345",
          required = true
      )
      @ValidAccountNumber
      @PathVariable String accountNumber,

      @Parameter(
          description = "Account check digit",
          example = "1",
          required = true
      )
      @ValidAccountDigit
      @RequestParam String digit,

      @Parameter(description = "Filter by transaction type")
      @RequestParam(required = false)
      TransactionType type,

      @Parameter(
          description = "Start date (inclusive)",
          example = "2026-01-01"
      )
      @RequestParam(required = false)
      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
      LocalDate startDate,

      @Parameter(
          description = "End date (inclusive)",
          example = "2026-01-31"
      )
      @RequestParam(required = false)
      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
      LocalDate endDate,

      @ParameterObject
      @PageableDefault(
          sort = {"createdAt", "id"},
          direction = Sort.Direction.DESC
      )
      Pageable pageable,
      @Parameter(
          description = "Snapshot token returned by the previous page request. "
              + "Reuse it to keep subsequent pages consistent."
      )
      @RequestHeader(name = SNAPSHOT_HEADER, required = false)
      String snapshotToken
  ) {
    SortWhitelist.validate(pageable, SORTABLE_PROPERTIES);

    TransactionPageResult result =
        transactionQueryService.findByAccountNumber(
            accountNumber,
            digit,
            type,
            startDate,
            endDate,
            pageable,
            snapshotToken
        );

    return ResponseEntity.ok()
        .header(SNAPSHOT_HEADER, result.snapshotToken())
        .body(result.page());
  }
}

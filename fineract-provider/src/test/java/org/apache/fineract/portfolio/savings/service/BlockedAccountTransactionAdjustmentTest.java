/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.fineract.portfolio.savings.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.apache.fineract.infrastructure.businessdate.domain.BusinessDateType;
import org.apache.fineract.infrastructure.configuration.domain.ConfigurationDomainService;
import org.apache.fineract.infrastructure.core.api.JsonCommand;
import org.apache.fineract.infrastructure.core.service.ThreadLocalContextUtil;
import org.apache.fineract.infrastructure.security.service.PlatformSecurityContext;
import org.apache.fineract.portfolio.account.service.AccountTransfersReadPlatformService;
import org.apache.fineract.portfolio.client.domain.ClientTransactionRepository;
import org.apache.fineract.portfolio.paymentdetail.service.PaymentDetailWritePlatformService;
import org.apache.fineract.portfolio.savings.DepositAccountType;
import org.apache.fineract.portfolio.savings.data.DepositAccountTransactionDataValidator;
import org.apache.fineract.portfolio.savings.data.SavingsAccountTransactionDataValidator;
import org.apache.fineract.portfolio.savings.domain.DepositAccountAssembler;
import org.apache.fineract.portfolio.savings.domain.FixedDepositAccount;
import org.apache.fineract.portfolio.savings.domain.RecurringDepositAccount;
import org.apache.fineract.portfolio.savings.domain.SavingsAccount;
import org.apache.fineract.portfolio.savings.domain.SavingsAccountAssembler;
import org.apache.fineract.portfolio.savings.domain.SavingsAccountSubStatusEnum;
import org.apache.fineract.portfolio.savings.domain.SavingsAccountTransaction;
import org.apache.fineract.portfolio.savings.domain.SavingsAccountTransactionRepository;
import org.apache.fineract.portfolio.savings.exception.SavingsAccountBlockedException;
import org.apache.fineract.portfolio.savings.exception.SavingsAccountCreditsBlockedException;
import org.apache.fineract.portfolio.savings.exception.SavingsAccountDebitsBlockedException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BlockedAccountTransactionAdjustmentTest {

    @Mock
    private PlatformSecurityContext context;
    @Mock
    private ConfigurationDomainService configurationDomainService;
    @Mock
    private SavingsAccountTransactionRepository savingsAccountTransactionRepository;
    @Mock
    private SavingsAccountTransactionDataValidator savingsAccountTransactionDataValidator;
    @Mock
    private DepositAccountTransactionDataValidator depositAccountTransactionDataValidator;
    @Mock
    private AccountTransfersReadPlatformService accountTransfersReadPlatformService;
    @Mock
    private ClientTransactionRepository clientTransactionRepository;
    @Mock
    private SavingsAccountAssembler savingAccountAssembler;
    @Mock
    private DepositAccountAssembler depositAccountAssembler;
    @Mock
    private PaymentDetailWritePlatformService paymentDetailWritePlatformService;

    @InjectMocks
    private SavingsAccountWritePlatformServiceJpaRepositoryImpl savingsService;
    @InjectMocks
    private FixedDepositAccountWritePlatformService fixedDepositService;
    @InjectMocks
    private RecurringDepositAccountWritePlatformService recurringDepositService;

    @BeforeEach
    void setUp() {
        ThreadLocalContextUtil.setBusinessDates(new HashMap<>(Map.of(BusinessDateType.BUSINESS_DATE, LocalDate.of(2024, 3, 15))));
    }

    @AfterEach
    void tearDown() {
        ThreadLocalContextUtil.reset();
    }

    @ParameterizedTest
    @CsvSource({ "BLOCK, false", "BLOCK, true", "BLOCK_DEBIT, false", "BLOCK_CREDIT, true" })
    void adjustSavingsTransaction_blockedAccount_isRefused(final SavingsAccountSubStatusEnum block, final boolean deposit) {
        final SavingsAccount account = blocked(mock(SavingsAccount.class), block);
        when(account.allowModify()).thenReturn(true);
        when(savingAccountAssembler.assembleFromInUserScope(1L, false)).thenReturn(account);
        transaction(deposit);

        assertThatThrownBy(() -> savingsService.adjustSavingsTransaction(1L, 2L, mock(JsonCommand.class)))
                .isInstanceOf(refusal(block));

        verify(account, never()).undoTransaction(anyLong());
        verify(savingsAccountTransactionRepository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @CsvSource({ "BLOCK, false", "BLOCK, true", "BLOCK_DEBIT, false", "BLOCK_CREDIT, true" })
    void adjustFixedDepositTransaction_blockedAccount_isRefused(final SavingsAccountSubStatusEnum block, final boolean deposit) {
        final FixedDepositAccount account = blocked(mock(FixedDepositAccount.class), block);
        when(account.isTransactionsAllowed()).thenReturn(true);
        when(depositAccountAssembler.assembleFromInUserScope(1L, DepositAccountType.FIXED_DEPOSIT)).thenReturn(account);
        transaction(deposit);

        assertThatThrownBy(() -> fixedDepositService.adjustFDTransaction(1L, 2L, mock(JsonCommand.class))).isInstanceOf(refusal(block));

        verify(account, never()).undoTransaction(anyLong());
        verify(savingsAccountTransactionRepository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @CsvSource({ "BLOCK, false", "BLOCK, true", "BLOCK_DEBIT, false", "BLOCK_CREDIT, true" })
    void adjustRecurringDepositTransaction_blockedAccount_isRefused(final SavingsAccountSubStatusEnum block, final boolean deposit) {
        final RecurringDepositAccount account = blocked(mock(RecurringDepositAccount.class), block);
        when(depositAccountAssembler.assembleFromInUserScope(1L, DepositAccountType.RECURRING_DEPOSIT)).thenReturn(account);
        transaction(deposit);

        assertThatThrownBy(() -> recurringDepositService.adjustRDTransaction(1L, 2L, mock(JsonCommand.class)))
                .isInstanceOf(refusal(block));

        verify(account, never()).undoTransaction(anyLong());
        verify(savingsAccountTransactionRepository, never()).saveAndFlush(any());
    }

    /** A mock account with the given block that runs the real block checks. */
    private static <T extends SavingsAccount> T blocked(final T account, final SavingsAccountSubStatusEnum block) {
        when(account.getSubStatus()).thenReturn(block.getValue());
        doCallRealMethod().when(account).validateForTransactionAdjustmentBlock(any());
        doCallRealMethod().when(account).validateForAccountBlock();
        doCallRealMethod().when(account).validateForDebitBlock();
        doCallRealMethod().when(account).validateForCreditBlock();
        return account;
    }

    private void transaction(final boolean deposit) {
        final SavingsAccountTransaction transaction = mock(SavingsAccountTransaction.class);
        when(transaction.isDeposit()).thenReturn(deposit);
        when(transaction.isWithdrawal()).thenReturn(!deposit);
        when(savingsAccountTransactionRepository.findOneByIdAndSavingsAccountId(2L, 1L)).thenReturn(transaction);
    }

    private static Class<? extends RuntimeException> refusal(final SavingsAccountSubStatusEnum block) {
        return switch (block) {
            case BLOCK_DEBIT -> SavingsAccountDebitsBlockedException.class;
            case BLOCK_CREDIT -> SavingsAccountCreditsBlockedException.class;
            default -> SavingsAccountBlockedException.class;
        };
    }
}

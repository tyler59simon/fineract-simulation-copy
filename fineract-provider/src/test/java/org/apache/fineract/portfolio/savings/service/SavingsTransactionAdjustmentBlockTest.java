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

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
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
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Answers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SavingsTransactionAdjustmentBlockTest {

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConfigurationDomainService configurationDomainService;
    @Mock
    private PlatformSecurityContext context;
    @Mock
    private SavingsAccountTransactionDataValidator savingsAccountTransactionDataValidator;
    @Mock
    private DepositAccountTransactionDataValidator depositAccountTransactionDataValidator;
    @Mock
    private AccountTransfersReadPlatformService accountTransfersReadPlatformService;
    @Mock
    private ClientTransactionRepository clientTransactionRepository;
    @Mock
    private SavingsAccountTransactionRepository savingsAccountTransactionRepository;
    @Mock
    private SavingsAccountAssembler savingAccountAssembler;
    @Mock
    private DepositAccountAssembler depositAccountAssembler;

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
    @CsvSource({ //
            "BLOCK, true", //
            "BLOCK, false", //
            "BLOCK_DEBIT, true", //
            "BLOCK_CREDIT, false" //
    })
    void blockRefusesTheAdjustment(final SavingsAccountSubStatusEnum block, final boolean withdrawal) {
        final Class<? extends RuntimeException> expected = switch (block) {
            case BLOCK -> SavingsAccountBlockedException.class;
            case BLOCK_DEBIT -> SavingsAccountDebitsBlockedException.class;
            default -> SavingsAccountCreditsBlockedException.class;
        };

        assertThatThrownBy(() -> account(block).validateForBlockOnAdjustment(original(withdrawal))).isInstanceOf(expected);
    }

    @ParameterizedTest
    @CsvSource({ //
            "NONE, true", //
            "NONE, false", //
            "BLOCK_DEBIT, false", //
            "BLOCK_CREDIT, true" //
    })
    void blockAllowsTheAdjustment(final SavingsAccountSubStatusEnum block, final boolean withdrawal) {
        assertThatNoException().isThrownBy(() -> account(block).validateForBlockOnAdjustment(original(withdrawal)));
    }

    @Test
    void adjustSavingsTransaction_blockedAccount_isRefusedBeforeAnythingIsReversed() {
        final SavingsAccount account = refusing(mock(SavingsAccount.class));
        when(account.allowModify()).thenReturn(true);
        when(savingAccountAssembler.assembleFromInUserScope(1L, false)).thenReturn(account);

        assertRefused(account, () -> savingsService.adjustSavingsTransaction(1L, 2L, command()));
    }

    @Test
    void adjustFDTransaction_blockedAccount_isRefusedBeforeAnythingIsReversed() {
        final FixedDepositAccount account = refusing(mock(FixedDepositAccount.class));
        when(account.isTransactionsAllowed()).thenReturn(true);
        when(depositAccountAssembler.assembleFromInUserScope(1L, DepositAccountType.FIXED_DEPOSIT)).thenReturn(account);

        assertRefused(account, () -> fixedDepositService.adjustFDTransaction(1L, 2L, command()));
    }

    @Test
    void adjustRDTransaction_blockedAccount_isRefusedBeforeAnythingIsReversed() {
        final RecurringDepositAccount account = refusing(mock(RecurringDepositAccount.class));
        when(depositAccountAssembler.assembleFromInUserScope(1L, DepositAccountType.RECURRING_DEPOSIT)).thenReturn(account);

        assertRefused(account, () -> recurringDepositService.adjustRDTransaction(1L, 2L, command()));
    }

    private void assertRefused(final SavingsAccount account, final ThrowingCallable adjust) {
        assertThatThrownBy(adjust).isInstanceOf(SavingsAccountDebitsBlockedException.class);

        verify(account, never()).undoTransaction(anyLong());
        verify(account, never()).withdraw(any(), anyBoolean(), anyBoolean(), any(), any());
    }

    private <T extends SavingsAccount> T refusing(final T account) {
        final SavingsAccountTransaction transaction = original(true);
        when(savingsAccountTransactionRepository.findOneByIdAndSavingsAccountId(2L, 1L)).thenReturn(transaction);
        doThrow(new SavingsAccountDebitsBlockedException(1L)).when(account).validateForBlockOnAdjustment(transaction);
        return account;
    }

    private JsonCommand command() {
        return mock(JsonCommand.class);
    }

    private SavingsAccount account(final SavingsAccountSubStatusEnum block) {
        final SavingsAccount account = mock(SavingsAccount.class, Answers.CALLS_REAL_METHODS);
        doReturn(block.getValue()).when(account).getSubStatus();
        return account;
    }

    private SavingsAccountTransaction original(final boolean withdrawal) {
        final SavingsAccountTransaction transaction = mock(SavingsAccountTransaction.class);
        when(transaction.isWithdrawal()).thenReturn(withdrawal);
        when(transaction.isDeposit()).thenReturn(!withdrawal);
        return transaction;
    }
}

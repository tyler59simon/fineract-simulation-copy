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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.apache.fineract.infrastructure.businessdate.domain.BusinessDateType;
import org.apache.fineract.infrastructure.core.api.JsonCommand;
import org.apache.fineract.infrastructure.core.service.ThreadLocalContextUtil;
import org.apache.fineract.portfolio.savings.DepositAccountType;
import org.apache.fineract.portfolio.savings.data.DepositAccountTransactionDataValidator;
import org.apache.fineract.portfolio.savings.domain.DepositAccountAssembler;
import org.apache.fineract.portfolio.savings.domain.FixedDepositAccount;
import org.apache.fineract.portfolio.savings.domain.SavingsAccountRepositoryWrapper;
import org.apache.fineract.portfolio.savings.domain.SavingsAccountTransaction;
import org.apache.fineract.portfolio.savings.domain.SavingsAccountTransactionRepository;
import org.apache.fineract.portfolio.savings.exception.SavingsAccountDebitsBlockedException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FixedDepositAccountWritePlatformServiceBlockTest {

    @Mock
    private org.apache.fineract.infrastructure.security.service.PlatformSecurityContext context;
    @Mock
    private org.apache.fineract.infrastructure.configuration.domain.ConfigurationDomainService configurationDomainService;
    @Mock
    private DepositAccountTransactionDataValidator depositAccountTransactionDataValidator;
    @Mock
    private SavingsAccountTransactionRepository savingsAccountTransactionRepository;
    @Mock
    private org.apache.fineract.portfolio.account.service.AccountTransfersReadPlatformService accountTransfersReadPlatformService;
    @Mock
    private DepositAccountAssembler depositAccountAssembler;
    @Mock
    private SavingsAccountRepositoryWrapper savingAccountRepositoryWrapper;

    @InjectMocks
    private FixedDepositAccountWritePlatformService service;

    @BeforeEach
    void setUp() {
        ThreadLocalContextUtil.setBusinessDates(new HashMap<>(Map.of(BusinessDateType.BUSINESS_DATE, LocalDate.of(2024, 2, 2))));
    }

    @AfterEach
    void tearDown() {
        ThreadLocalContextUtil.reset();
    }

    @Test
    void adjustFDTransaction_refusedByAccountBlock_leavesTheOriginalInPlace() {
        SavingsAccountTransaction original = withdrawal();
        FixedDepositAccount account = mock(FixedDepositAccount.class);
        when(account.isTransactionsAllowed()).thenReturn(true);
        when(depositAccountAssembler.assembleFromInUserScope(1L, DepositAccountType.FIXED_DEPOSIT)).thenReturn(account);
        JsonCommand command = mock(JsonCommand.class);
        doThrow(new SavingsAccountDebitsBlockedException(1L)).when(account).validateForBlockOnAdjustment(original);

        assertThatThrownBy(() -> service.adjustFDTransaction(1L, 2L, command)).isInstanceOf(SavingsAccountDebitsBlockedException.class);

        verify(account, never()).undoTransaction(anyLong());
        verify(savingAccountRepositoryWrapper, never()).saveAndFlush(any());
    }

    private SavingsAccountTransaction withdrawal() {
        SavingsAccountTransaction transaction = mock(SavingsAccountTransaction.class);
        when(transaction.isWithdrawal()).thenReturn(true);
        when(savingsAccountTransactionRepository.findOneByIdAndSavingsAccountId(2L, 1L)).thenReturn(transaction);
        return transaction;
    }
}

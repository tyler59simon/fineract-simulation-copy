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
package org.apache.fineract.portfolio.savings.domain;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.apache.fineract.portfolio.savings.exception.SavingsAccountBlockedException;
import org.apache.fineract.portfolio.savings.exception.SavingsAccountCreditsBlockedException;
import org.apache.fineract.portfolio.savings.exception.SavingsAccountDebitsBlockedException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SavingsAccountBlockedAdjustmentTest {

    @ParameterizedTest
    @CsvSource({ "BLOCK,true", "BLOCK,false", "BLOCK_DEBIT,true", "BLOCK_CREDIT,false" })
    void adjustmentIsRejectedWhenANewTransactionOfThatTypeWouldBe(SavingsAccountSubStatusEnum subStatus, boolean withdrawal) {
        Class<? extends RuntimeException> expected = switch (subStatus) {
            case BLOCK_DEBIT -> SavingsAccountDebitsBlockedException.class;
            case BLOCK_CREDIT -> SavingsAccountCreditsBlockedException.class;
            default -> SavingsAccountBlockedException.class;
        };

        assertThatThrownBy(() -> accountWith(subStatus).validateForBlockedAdjustment(transaction(withdrawal))).isInstanceOf(expected);
    }

    @ParameterizedTest
    @CsvSource({ "NONE,true", "NONE,false", "BLOCK_DEBIT,false", "BLOCK_CREDIT,true" })
    void adjustmentIsAllowedWhenANewTransactionOfThatTypeWouldBe(SavingsAccountSubStatusEnum subStatus, boolean withdrawal) {
        assertThatNoException().isThrownBy(() -> accountWith(subStatus).validateForBlockedAdjustment(transaction(withdrawal)));
    }

    private static SavingsAccount accountWith(SavingsAccountSubStatusEnum subStatus) {
        SavingsAccount account = mock(SavingsAccount.class, CALLS_REAL_METHODS);
        account.sub_status = subStatus.getValue();
        return account;
    }

    private static SavingsAccountTransaction transaction(boolean withdrawal) {
        SavingsAccountTransaction transaction = mock(SavingsAccountTransaction.class);
        when(transaction.isWithdrawal()).thenReturn(withdrawal);
        return transaction;
    }
}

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
import org.springframework.test.util.ReflectionTestUtils;

class SavingsAccountAdjustmentBlockTest {

    // sub status: 0 none, 400 blocked, 500 credits blocked, 600 debits blocked
    @ParameterizedTest
    @CsvSource({ "400, true", "400, false", "600, true", "500, false" })
    void adjustmentAgainstTheBlockIsRefused(int subStatus, boolean isWithdrawal) {
        Class<? extends RuntimeException> expected = switch (subStatus) {
            case 400 -> SavingsAccountBlockedException.class;
            case 500 -> SavingsAccountCreditsBlockedException.class;
            default -> SavingsAccountDebitsBlockedException.class;
        };

        assertThatThrownBy(() -> account(subStatus).validateForBlockOnAdjustment(original(isWithdrawal))).isInstanceOf(expected);
    }

    @ParameterizedTest
    @CsvSource({ "0, true", "0, false", "500, true", "600, false" })
    void adjustmentTheBlockDoesNotCoverIsAllowed(int subStatus, boolean isWithdrawal) {
        assertThatNoException().isThrownBy(() -> account(subStatus).validateForBlockOnAdjustment(original(isWithdrawal)));
    }

    private static SavingsAccount account(int subStatus) {
        SavingsAccount account = mock(SavingsAccount.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(account, "sub_status", subStatus);
        return account;
    }

    private static SavingsAccountTransaction original(boolean isWithdrawal) {
        SavingsAccountTransaction transaction = mock(SavingsAccountTransaction.class);
        when(transaction.isWithdrawal()).thenReturn(isWithdrawal);
        return transaction;
    }
}

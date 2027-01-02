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
package org.mockito.configuration;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Set;
import org.mockito.stubbing.Answer;

/**
 * Added for the grade only. The tests of the real change cannot know a method that somebody else added to a mocked
 * class, and on a mock it would do nothing. So such a method runs for real. Everything else on a mock stays as it was.
 */
public class MockitoConfiguration extends DefaultMockitoConfiguration {

    private static final Set<String> ADDED_METHODS = Set.of("org.apache.fineract.accounting.journalentry.service.AccountingProcessorHelperImpl#findLinkedGLAccountForSavingsCharges/3", "org.apache.fineract.accounting.journalentry.service.AccountingProcessorHelperImpl#findLinkedGLAccountForSavingsProduct/3", "org.apache.fineract.accounting.journalentry.service.AccountingProcessorHelperImpl#persistSavingsJournalEntry/1", "org.apache.fineract.accounting.journalentry.service.AccountingProcessorHelperImpl#readMappingWithoutFlush/1");

    @Override
    public Answer<Object> getDefaultAnswer() {
        final Answer<Object> usual = super.getDefaultAnswer();
        return call -> {
            final Method method = call.getMethod();
            final boolean added = ADDED_METHODS
                    .contains(method.getDeclaringClass().getName() + "#" + method.getName() + "/" + method.getParameterCount());
            return added && !Modifier.isAbstract(method.getModifiers()) ? call.callRealMethod() : usual.answer(call);
        };
    }
}

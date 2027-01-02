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
package org.apache.fineract.infrastructure.core.jersey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.apache.fineract.TestConfiguration;
import org.apache.fineract.infrastructure.core.annotation.PartialResponseParameters;
import org.apache.fineract.infrastructure.core.exceptionmapper.UnsupportedParameterExceptionMapper;
import org.apache.fineract.portfolio.loanaccount.api.LoanChargesApiConstants;
import org.apache.fineract.portfolio.loanaccount.api.LoanChargesApiResource;
import org.apache.fineract.portfolio.loanaccount.api.LoanDisbursementDetailApiResource;
import org.apache.fineract.portfolio.loanaccount.data.DisbursementData;
import org.apache.fineract.portfolio.loanaccount.data.LoanChargeData;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;

/**
 * Checks that the {@code fields} query parameter applies to the loan charge reads and the disbursement detail read.
 */
@SpringBootTest
@ContextConfiguration(classes = TestConfiguration.class)
public class LoanPartialResponseTest {

    @Autowired
    @Qualifier("objectMapper")
    private ObjectMapper objectMapper;

    private ContainerResponseContext responseContext;

    @Test
    public void testLoanChargeListIsLimitedToTheRequestedFields() throws IOException {
        LoanChargeData loanCharge = LoanChargeData.builder().id(1L).name("fee").amount(new BigDecimal("25.000000"))
                .dueDate(LocalDate.of(2026, 3, 15)).build();

        filter(LoanChargesApiResource.class, "retrieveAllLoanCharges", "name,amount", List.of(loanCharge));

        String json = objectMapper.writeValueAsString(entity());
        assertTrue(json.contains("\"name\":\"fee\""));
        assertTrue(json.contains("\"amount\":25.000000"));
        assertTrue(!json.contains("\"id\""));
        // not a supported parameter, so it stays, in the legacy date format
        assertTrue(json.contains("\"dueDate\":[2026,3,15]"));
    }

    @Test
    public void testDisbursementDetailIsLimitedToTheRequestedFields() throws IOException {
        filter(LoanDisbursementDetailApiResource.class, "retriveDetail", "expectedDisbursementDate", disbursement());

        String json = objectMapper.writeValueAsString(entity());
        assertTrue(json.contains("\"expectedDisbursementDate\":[2026,2,1]"));
        assertTrue(!json.contains("\"principal\""));
        assertTrue(!json.contains("\"id\""));
    }

    @Test
    public void testUnknownFieldIsRejected() {
        filter(LoanChargesApiResource.class, "retrieveLoanCharge", "bogus", LoanChargeData.builder().id(1L).build());
        verify(responseContext).setStatus(Response.Status.BAD_REQUEST.getStatusCode());

        filter(LoanDisbursementDetailApiResource.class, "retriveDetail", "bogus", disbursement());
        verify(responseContext).setStatus(Response.Status.BAD_REQUEST.getStatusCode());
    }

    @Test
    public void testLoanChargeFieldsMatchTheOnesTheBatchApiSupports() {
        PartialResponseParameters parameters = LoanChargesApiResource.class.getAnnotation(PartialResponseParameters.class);

        assertEquals(LoanChargesApiConstants.LOAN_CHARGE_RESPONSE_DATA_PARAMETERS, Set.copyOf(Arrays.asList(parameters.value())));
    }

    private static DisbursementData disbursement() {
        return new DisbursementData(1L, 2L, LocalDate.of(2026, 2, 1), null, new BigDecimal("6000"), null, null, null, null);
    }

    private void filter(Class<?> resourceClass, String methodName, String fields, Object entity) {
        Method method = Arrays.stream(resourceClass.getMethods()).filter(m -> m.getName().equals(methodName)).findFirst().orElseThrow();
        ResourceInfo resourceInfo = mock(ResourceInfo.class);
        lenient().when(resourceInfo.getResourceMethod()).thenReturn(method);
        lenient().when(resourceInfo.getResourceClass()).thenAnswer(invocation -> resourceClass);

        MultivaluedHashMap<String, String> queryParameters = new MultivaluedHashMap<>();
        queryParameters.putSingle("fields", fields);
        UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getQueryParameters()).thenReturn(queryParameters);
        ContainerRequestContext requestContext = mock(ContainerRequestContext.class);
        when(requestContext.getUriInfo()).thenReturn(uriInfo);
        when(requestContext.getMethod()).thenReturn(HttpMethod.GET);

        responseContext = mock(ContainerResponseContext.class);
        when(responseContext.getStatusInfo()).thenReturn(Response.Status.OK);
        when(responseContext.getMediaType()).thenReturn(MediaType.APPLICATION_JSON_TYPE);
        when(responseContext.getEntity()).thenReturn(entity);
        lenient().when(responseContext.getEntityAnnotations()).thenReturn(new Annotation[0]);

        PartialResponseFilter filter = new PartialResponseFilter(objectMapper, new UnsupportedParameterExceptionMapper());
        filter.setResourceInfo(resourceInfo);
        filter.filter(requestContext, responseContext);
    }

    private Object entity() {
        ArgumentCaptor<Object> entity = ArgumentCaptor.forClass(Object.class);
        verify(responseContext).setEntity(entity.capture(), any(), any());
        return entity.getValue();
    }
}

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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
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
 * Checks that {@code ?fields=} limits the loan charge reads and the disbursement detail read.
 */
@SpringBootTest
@ContextConfiguration(classes = TestConfiguration.class)
public class LoanChargeAndDisbursementPartialResponseTest {

    @Autowired
    @Qualifier("objectMapper")
    private ObjectMapper objectMapper;

    private final ContainerResponseContext responseContext = mock(ContainerResponseContext.class);

    @Test
    void loanChargeReadsAreLimitedToTheRequestedFields() {
        LoanChargeData charge = LoanChargeData.builder().id(1L).name("fee").amount(new BigDecimal("100.000000"))
                .dueDate(LocalDate.of(2026, 3, 15)).build();

        filter(LoanChargesApiResource.class, "retrieveLoanCharge", charge, "name,amount");

        JsonNode json = prunedEntity();
        assertEquals("fee", json.get("name").asText());
        assertEquals("100.000000", json.get("amount").asText());
        assertFalse(json.has("id"));
        // not in the supported set, so it stays, with the legacy date format
        assertEquals("[2026,3,15]", json.get("dueDate").toString());
    }

    @Test
    void disbursementDetailIsLimitedToTheRequestedFields() {
        DisbursementData disbursement = new DisbursementData(1L, 2L, LocalDate.of(2026, 2, 1), null, new BigDecimal("6000"), null, null,
                null, null);

        filter(LoanDisbursementDetailApiResource.class, "retriveDetail", disbursement, "expectedDisbursementDate");

        JsonNode json = prunedEntity();
        assertEquals("[2026,2,1]", json.get("expectedDisbursementDate").toString());
        assertFalse(json.has("id"));
        assertFalse(json.has("principal"));
    }

    @Test
    void unknownFieldNamesAreRejected() {
        filter(LoanChargesApiResource.class, "retrieveAllLoanCharges", List.of(LoanChargeData.builder().id(1L).build()), "bogus");
        filter(LoanDisbursementDetailApiResource.class, "retriveDetail",
                new DisbursementData(1L, 2L, null, null, BigDecimal.TEN, null, null, null, null), "bogus");

        verify(responseContext, times(2)).setStatus(Response.Status.BAD_REQUEST.getStatusCode());
    }

    @Test
    void restAndBatchSupportTheSameLoanChargeFields() {
        String[] declared = LoanChargesApiResource.class.getAnnotation(PartialResponseParameters.class).value();

        assertEquals(LoanChargesApiConstants.LOAN_CHARGE_RESPONSE_DATA_PARAMETERS, Set.copyOf(Arrays.asList(declared)));
    }

    private void filter(final Class<?> resource, final String methodName, final Object entity, final String fields) {
        final PartialResponseFilter filter = new PartialResponseFilter(objectMapper, new UnsupportedParameterExceptionMapper());
        final ResourceInfo resourceInfo = mock(ResourceInfo.class);
        final Method method = Arrays.stream(resource.getDeclaredMethods()).filter(m -> m.getName().equals(methodName)).findFirst()
                .orElseThrow();
        when(resourceInfo.getResourceClass()).thenAnswer(invocation -> resource);
        when(resourceInfo.getResourceMethod()).thenReturn(method);
        filter.setResourceInfo(resourceInfo);

        final ContainerRequestContext requestContext = mock(ContainerRequestContext.class);
        final UriInfo uriInfo = mock(UriInfo.class);
        final MultivaluedMap<String, String> query = new MultivaluedHashMap<>();
        query.putSingle("fields", fields);
        when(uriInfo.getQueryParameters()).thenReturn(query);
        when(requestContext.getUriInfo()).thenReturn(uriInfo);
        when(requestContext.getMethod()).thenReturn(HttpMethod.GET);
        when(responseContext.getStatusInfo()).thenReturn(Response.Status.OK);
        when(responseContext.getMediaType()).thenReturn(MediaType.APPLICATION_JSON_TYPE);
        when(responseContext.getEntityAnnotations()).thenReturn(new Annotation[0]);
        when(responseContext.getEntity()).thenReturn(entity);

        filter.filter(requestContext, responseContext);
    }

    private JsonNode prunedEntity() {
        final ArgumentCaptor<Object> entity = ArgumentCaptor.forClass(Object.class);
        verify(responseContext).setEntity(entity.capture(), any(), any());
        return (JsonNode) entity.getValue();
    }
}

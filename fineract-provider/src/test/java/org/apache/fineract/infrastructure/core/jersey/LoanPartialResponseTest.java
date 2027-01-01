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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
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
import org.apache.fineract.infrastructure.core.data.ApiGlobalErrorResponse;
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
 * Checks that the loan charge and disbursement detail reads still honour {@code ?fields=}.
 */
@SpringBootTest
@ContextConfiguration(classes = TestConfiguration.class)
public class LoanPartialResponseTest {

    @Autowired
    @Qualifier("objectMapper")
    private ObjectMapper objectMapper;

    private final ContainerResponseContext responseContext = mock(ContainerResponseContext.class);

    @Test
    public void testEveryLoanChargeReadAppliesTheFields() {
        List<Method> reads = Arrays.stream(LoanChargesApiResource.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(GET.class)).toList();
        assertEquals(8, reads.size());
        for (Method read : reads) {
            ContainerResponseContext response = mock(ContainerResponseContext.class);
            filter(response, LoanChargesApiResource.class, read, "name", charge());

            JsonNode json = captureEntity(response);
            assertEquals("fee", json.get("name").asText(), read.toString());
            assertEquals(false, json.has("amount"), read.toString());
        }
    }

    @Test
    public void testLoanChargeAllowListMatchesTheBatchApi() {
        PartialResponseParameters parameters = LoanChargesApiResource.class.getAnnotation(PartialResponseParameters.class);

        assertEquals(LoanChargesApiConstants.LOAN_CHARGE_RESPONSE_DATA_PARAMETERS, Set.of(parameters.value()));
    }

    @Test
    public void testUnknownLoanChargeFieldIsRejected() {
        filter(responseContext, LoanChargesApiResource.class, loanChargeRead(), "bogus", charge());

        assertRejected();
    }

    @Test
    public void testDisbursementDetailAppliesTheFields() {
        filter(responseContext, LoanDisbursementDetailApiResource.class, disbursementRead(), "principal,expectedDisbursementDate",
                disbursement());

        JsonNode json = captureEntity(responseContext);
        assertEquals(false, json.has("id"));
        assertEquals(new BigDecimal("6000.000000"), json.get("principal").decimalValue());
        assertEquals("[2026,2,1]", json.get("expectedDisbursementDate").toString());
    }

    @Test
    public void testUnknownDisbursementDetailFieldIsRejected() {
        filter(responseContext, LoanDisbursementDetailApiResource.class, disbursementRead(), "bogus", disbursement());

        assertRejected();
    }

    private static LoanChargeData charge() {
        return LoanChargeData.builder().id(1L).name("fee").amount(BigDecimal.TEN).build();
    }

    private static DisbursementData disbursement() {
        return new DisbursementData(1L, 2L, LocalDate.of(2026, 2, 1), null, new BigDecimal("6000.000000"), null, null, null, null);
    }

    private static Method loanChargeRead() {
        return Arrays.stream(LoanChargesApiResource.class.getDeclaredMethods()).filter(method -> method.isAnnotationPresent(GET.class))
                .findFirst().orElseThrow();
    }

    private static Method disbursementRead() {
        return Arrays.stream(LoanDisbursementDetailApiResource.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(GET.class)).findFirst().orElseThrow();
    }

    private void filter(ContainerResponseContext response, Class<?> resourceClass, Method method, String fields, Object entity) {
        MultivaluedHashMap<String, String> queryParameters = new MultivaluedHashMap<>();
        queryParameters.putSingle("fields", fields);
        UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getQueryParameters()).thenReturn(queryParameters);
        ContainerRequestContext request = mock(ContainerRequestContext.class);
        when(request.getUriInfo()).thenReturn(uriInfo);
        when(request.getMethod()).thenReturn(HttpMethod.GET);
        ResourceInfo resourceInfo = mock(ResourceInfo.class);
        when(resourceInfo.getResourceClass()).thenAnswer(invocation -> resourceClass);
        when(resourceInfo.getResourceMethod()).thenReturn(method);
        when(response.getStatusInfo()).thenReturn(Response.Status.OK);
        when(response.getMediaType()).thenReturn(MediaType.APPLICATION_JSON_TYPE);
        when(response.getEntityAnnotations()).thenReturn(new Annotation[0]);
        when(response.getEntity()).thenReturn(entity);

        PartialResponseFilter underTest = new PartialResponseFilter(objectMapper, new UnsupportedParameterExceptionMapper());
        underTest.setResourceInfo(resourceInfo);
        underTest.filter(request, response);
    }

    private static JsonNode captureEntity(ContainerResponseContext response) {
        ArgumentCaptor<Object> entity = ArgumentCaptor.forClass(Object.class);
        verify(response).setEntity(entity.capture(), any(), any());
        return (JsonNode) entity.getValue();
    }

    private void assertRejected() {
        verify(responseContext).setStatus(Response.Status.BAD_REQUEST.getStatusCode());
        ArgumentCaptor<Object> entity = ArgumentCaptor.forClass(Object.class);
        verify(responseContext).setEntity(entity.capture(), any(), any());
        assertInstanceOf(ApiGlobalErrorResponse.class, entity.getValue());
    }
}

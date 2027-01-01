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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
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
 * Checks {@code ?fields=} on the loan charge reads and the disbursement detail read.
 */
@SpringBootTest
@ContextConfiguration(classes = TestConfiguration.class)
public class LoanReadsPartialResponseTest {

    @Autowired
    @Qualifier("objectMapper")
    private ObjectMapper objectMapper;

    private final ContainerResponseContext responseContext = mock(ContainerResponseContext.class);

    @Test
    public void testLoanChargesAreLimitedToTheRequestedFields() throws Exception {
        LoanChargeData charge = LoanChargeData.builder().id(1L).name("fee").dueDate(LocalDate.of(2026, 3, 15)).build();

        filter(LoanChargesApiResource.class, "name", List.of(charge));

        String json = objectMapper.writeValueAsString(capturedEntity());
        assertEquals(false, json.contains("\"id\""), json);
        assertEquals(true, json.contains("\"name\":\"fee\""));
        // not one of the supported fields, so always written, with the legacy date format
        assertEquals(true, json.contains("\"dueDate\":[2026,3,15]"));
    }

    @Test
    public void testDisbursementDetailIsLimitedToTheRequestedFields() throws Exception {
        DisbursementData disbursement = new DisbursementData(1L, 2L, LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 3),
                new BigDecimal("6000.000000"), null, null, null, null);

        filter(LoanDisbursementDetailApiResource.class, "principal,expectedDisbursementDate", disbursement);

        // loanId is not one of the supported fields, so it is always written
        assertEquals("{\"loanId\":2,\"expectedDisbursementDate\":[2026,2,1],\"principal\":6000.000000}",
                objectMapper.writeValueAsString(capturedEntity()));
    }

    @Test
    public void testUnknownFieldIsRejected() {
        filter(LoanChargesApiResource.class, "bogus", LoanChargeData.builder().id(1L).build());

        verify(responseContext).setStatus(Response.Status.BAD_REQUEST.getStatusCode());
    }

    @Test
    public void testLoanChargeFieldsMatchTheBatchApi() {
        assertEquals(LoanChargesApiConstants.LOAN_CHARGE_RESPONSE_DATA_PARAMETERS,
                Set.of(LoanChargesApiResource.class.getAnnotation(PartialResponseParameters.class).value()));
    }

    @Test
    public void testOnlyTheDisbursementReadTakesFields() {
        assertNull(LoanDisbursementDetailApiResource.class.getAnnotation(PartialResponseParameters.class));
        for (Method method : LoanDisbursementDetailApiResource.class.getDeclaredMethods()) {
            assertEquals(method.getName().equals("retriveDetail"), method.isAnnotationPresent(PartialResponseParameters.class),
                    method.getName());
        }
    }

    private static Method disbursementMethod(String name) {
        return Arrays.stream(LoanDisbursementDetailApiResource.class.getDeclaredMethods()).filter(method -> method.getName().equals(name))
                .findFirst().orElseThrow();
    }

    private void filter(Class<?> resourceClass, String fields, Object entity) {
        MultivaluedMap<String, String> queryParameters = new MultivaluedHashMap<>();
        queryParameters.putSingle("fields", fields);
        UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getQueryParameters()).thenReturn(queryParameters);
        ContainerRequestContext requestContext = mock(ContainerRequestContext.class);
        when(requestContext.getUriInfo()).thenReturn(uriInfo);
        when(requestContext.getMethod()).thenReturn(HttpMethod.GET);
        when(responseContext.getStatusInfo()).thenReturn(Response.Status.OK);
        when(responseContext.getMediaType()).thenReturn(MediaType.APPLICATION_JSON_TYPE);
        when(responseContext.getEntityAnnotations()).thenReturn(new Annotation[0]);
        when(responseContext.getEntity()).thenReturn(entity);
        ResourceInfo resourceInfo = mock(ResourceInfo.class);
        when(resourceInfo.getResourceClass()).thenAnswer(invocation -> resourceClass);
        if (resourceClass == LoanDisbursementDetailApiResource.class) {
            // the disbursement detail declares its fields on the read method only
            when(resourceInfo.getResourceMethod()).thenReturn(disbursementMethod("retriveDetail"));
        }

        PartialResponseFilter filter = new PartialResponseFilter(objectMapper, new UnsupportedParameterExceptionMapper());
        filter.setResourceInfo(resourceInfo);
        filter.filter(requestContext, responseContext);
    }

    private Object capturedEntity() {
        ArgumentCaptor<Object> entity = ArgumentCaptor.forClass(Object.class);
        verify(responseContext).setEntity(entity.capture(), any(), any());
        return entity.getValue();
    }
}

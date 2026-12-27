/*
 * Copyright 2013-2025 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package net.logstash.logback.composite.accessevent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;

import java.io.StringWriter;

import ch.qos.logback.access.common.spi.IAccessEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
public class AccessEventNestedJsonProviderTest {

    @InjectMocks
    private AccessEventNestedJsonProvider provider;
    
    @Mock
    private JsonGenerator generator;
    
    @Mock
    private IAccessEvent event;
    
    @Mock
    private AccessEventJsonProviders providers;

    @BeforeEach
    void beforeEach() {
        provider.setProviders(providers);
    }

    @Test
    public void testWrite() {
        
        provider.setFieldName("newFieldName");
        
        provider.writeTo(generator, event);
        
        InOrder inOrder = inOrder(generator, providers);
        
        inOrder.verify(generator).writeObjectPropertyStart("newFieldName");
        inOrder.verify(providers).writeTo(generator, event);
        inOrder.verify(generator).writeEndObject();
    }

    @Test
    public void omitIfEmptyRecognizesNumericPropertyIds() {
        provider.setOmitIfEmpty(true);
        provider.setFieldName("access");
        doAnswer(invocation -> {
            JsonGenerator output = invocation.getArgument(0);
            output.writePropertyId(7).writeString("value");
            return null;
        }).when(providers).writeTo(any(), same(event));

        StringWriter writer = new StringWriter();
        try (JsonGenerator output = JsonMapper.builder().build().createGenerator(writer)) {
            output.writeStartObject();
            provider.writeTo(output, event);
            output.writeEndObject();
        }
        assertThat(writer).hasToString("{\"access\":{\"7\":\"value\"}}");
    }

}

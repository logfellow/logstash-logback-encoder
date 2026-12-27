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
package net.logstash.logback.composite.loggingevent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.StringWriter;
import java.util.List;
import java.util.Map;

import net.logstash.logback.marker.Markers;

import ch.qos.logback.classic.spi.ILoggingEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.io.SerializedString;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
public class LoggingEventNestedJsonProviderTest {

    @InjectMocks
    private LoggingEventNestedJsonProvider provider;
    
    @Mock
    private JsonGenerator generator;
    
    @Mock
    private ILoggingEvent event;
    
    @Mock
    private LoggingEventJsonProviders providers;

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
    public void omitIfEmptyOnlyOmitsObjectsWithoutFields() {
        MdcJsonProvider mdc = new MdcJsonProvider();
        mdc.addIncludeMdcKeyName("id");
        LoggingEventJsonProviders children = new LoggingEventJsonProviders();
        children.addMdc(mdc);
        provider.setProviders(children);
        when(event.getMDCPropertyMap()).thenReturn(Map.of("other", "ignored"));

        assertThat(writeEvent()).isEqualTo("{\"nested\":{},\"after\":true}");
        provider.setOmitIfEmpty(true);
        assertThat(writeEvent()).isEqualTo("{\"after\":true}");

        when(event.getMDCPropertyMap()).thenReturn(Map.of("id", "42"));
        assertThat(writeEvent()).isEqualTo("{\"nested\":{\"id\":\"42\"},\"after\":true}");
        verify(event, times(3)).getMDCPropertyMap();
    }

    @Test
    public void omitIfEmptyPreservesExplicitNullsAndEmptyChildren() {
        provider.setOmitIfEmpty(true);
        doAnswer(invocation -> {
            JsonGenerator output = invocation.getArgument(0);
            output.writeName(new SerializedString("value")).writeNull();
            output.writeObjectPropertyStart("child").writeEndObject();
            return null;
        }).when(providers).writeTo(any(), same(event));

        assertThat(writeEvent()).isEqualTo("{\"nested\":{\"value\":null,\"child\":{}},\"after\":true}");
        verify(providers).writeTo(any(), same(event));
    }

    @Test
    public void omitIfEmptyHandlesCopiedPropertiesAndDelegatesValues() {
        provider.setOmitIfEmpty(true);
        doAnswer(invocation -> {
            JsonGenerator output = invocation.getArgument(0);
            try (JsonParser parser = JsonMapper.builder().build().createParser("{\"copied\":1}")) {
                parser.nextToken();
                parser.nextToken();
                output.copyCurrentStructure(parser);
            }
            output.writePOJOProperty("id", "42");
            return null;
        }).when(providers).writeTo(any(), same(event));

        provider.writeTo(generator, event);
        InOrder order = inOrder(generator);
        order.verify(generator).writeObjectPropertyStart("nested");
        order.verify(generator).writeName("copied");
        order.verify(generator).writePOJO("42");
        order.verify(generator).writeEndObject();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void omitIfEmptyKeepsTheChildValueLocal(boolean writeField) {
        provider.setOmitIfEmpty(true);
        doAnswer(invocation -> {
            JsonGenerator output = invocation.getArgument(0);
            assertThat(output.currentValue()).isNull();
            output.assignCurrentValue(event);
            if (writeField) {
                output.writeNumberProperty("id", 42);
            }
            assertThat(output.currentValue()).isSameAs(event);
            return null;
        }).when(providers).writeTo(any(), same(event));

        assertThat(writeEvent()).isEqualTo(writeField ? "{\"nested\":{\"id\":42},\"after\":true}" : "{\"after\":true}");
    }

    @Test
    public void omitIfEmptyKeepsUnwrappedMarkerFieldsNested() {
        record Fields(String id) { }
        LoggingEventJsonProviders children = new LoggingEventJsonProviders();
        children.addLogstashMarkers(new LogstashMarkersJsonProvider());
        provider.setProviders(children);
        provider.setOmitIfEmpty(true);
        when(event.getMarkerList()).thenReturn(List.of(Markers.appendFields(new Fields("42"))));

        assertThat(writeEvent()).isEqualTo("{\"nested\":{\"id\":\"42\"},\"after\":true}");
    }

    private String writeEvent() {
        Object parent = new Object();
        StringWriter writer = new StringWriter();
        try (JsonGenerator output = JsonMapper.builder().build().createGenerator(writer)) {
            output.writeStartObject(parent);
            provider.writeTo(output, event);
            assertThat(output.currentValue()).isSameAs(parent);
            output.writeBooleanProperty("after", true);
            output.writeEndObject();
        }
        return writer.toString();
    }

    
    /*
     * start/stop cascaded to the enclosed JsonProviders
     */
    @Test
    public void startStopProviders() {
        provider.start();
        verify(providers).start();
        
        provider.stop();
        verify(providers).stop();
    }
    
    /*
     * ObjectMapper set on the enclosed JsonProviders as well
     */
    @Test
    public void objectMapperOnProviders() {
        JsonMapper jsonMapper = JsonMapper.builder().build();
        provider.setObjectMapper(jsonMapper);
        verify(providers).setObjectMapper(jsonMapper);
    }
}

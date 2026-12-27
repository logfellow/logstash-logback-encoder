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
package net.logstash.logback.composite;

import java.util.Objects;

import ch.qos.logback.access.common.spi.IAccessEvent;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.spi.DeferredProcessingAware;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.SerializableString;
import tools.jackson.core.util.JsonGeneratorDelegate;
import tools.jackson.databind.ObjectMapper;

/**
 * A {@link JsonProvider} that nests other providers within a subobject.
 * 
 * @param <Event> type of event ({@link ILoggingEvent} or {@link IAccessEvent}).
 */
public abstract class AbstractNestedJsonProvider<Event extends DeferredProcessingAware> extends AbstractFieldJsonProvider<Event> implements ObjectMapperAware {
    
    public static final String FIELD_NESTED = "nested";
    
    /**
     * The providers that are used to populate the output nested JSON object.
     */
    private JsonProviders<Event> jsonProviders = new JsonProviders<>();

    private boolean omitIfEmpty;
    
    public AbstractNestedJsonProvider() {
        setFieldName(FIELD_NESTED);
    }
    
    @Override
    public void start() {
        getProviders().start();
        super.start();
    }
    
    @Override
    public void stop() {
        // stop components in reverse order they were started
        super.stop();
        getProviders().stop();
    }
    
    @Override
    public void writeTo(JsonGenerator generator, Event event) {
        if (!omitIfEmpty) {
            generator.writeObjectPropertyStart(getFieldName());
            jsonProviders.writeTo(generator, event);
            generator.writeEndObject();
            return;
        }

        DeferredObjectGenerator nested = new DeferredObjectGenerator(generator, getFieldName());
        jsonProviders.writeTo(nested, event);
        if (nested.started) {
            generator.writeEndObject();
        }
    }
    
    public JsonProviders<Event> getProviders() {
        return jsonProviders;
    }
    
    public void setProviders(JsonProviders<Event> jsonProviders) {
        this.jsonProviders = Objects.requireNonNull(jsonProviders);
    }

    public boolean isOmitIfEmpty() {
        return omitIfEmpty;
    }

    /**
     * Omit this nested object if its providers write no fields. Defaults to false.
     */
    public void setOmitIfEmpty(boolean omitIfEmpty) {
        this.omitIfEmpty = omitIfEmpty;
    }

    @Override
    public void setObjectMapper(ObjectMapper objectMapper) {
        getProviders().setObjectMapper(Objects.requireNonNull(objectMapper));
    }
    
    @Override
    public void prepareForDeferredProcessing(Event event) {
        super.prepareForDeferredProcessing(event);
        getProviders().prepareForDeferredProcessing(event);
    }

    /**
     * Start the object on the first property, without buffering or running providers twice.
     */
    private static final class DeferredObjectGenerator extends JsonGeneratorDelegate {
        private final String fieldName;
        private boolean started;
        private Object pendingValue;

        DeferredObjectGenerator(JsonGenerator generator, String fieldName) {
            super(generator, false);
            this.fieldName = fieldName;
        }

        // Unwrapping serializers can assign a value before writing their first field.
        // Until then the delegate's current value still belongs to the parent.
        @Override
        public Object currentValue() {
            return started ? super.currentValue() : pendingValue;
        }

        @Override
        public void assignCurrentValue(Object value) {
            if (started) {
                super.assignCurrentValue(value);
            } else {
                pendingValue = value;
            }
        }

        private void startIfNeeded() {
            if (!started) {
                delegate.writeObjectPropertyStart(fieldName);
                delegate.assignCurrentValue(pendingValue);
                started = true;
                // Intercept copied names until the first field, then let the generator serialize values.
                delegateCopyMethods = true;
            }
        }

        @Override
        public JsonGenerator writeName(String name) {
            startIfNeeded();
            return super.writeName(name);
        }

        @Override
        public JsonGenerator writeName(SerializableString name) {
            startIfNeeded();
            return super.writeName(name);
        }

        @Override
        public JsonGenerator writePropertyId(long id) {
            startIfNeeded();
            return super.writePropertyId(id);
        }
    }
}

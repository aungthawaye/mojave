package org.mojave.component.misc;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.validation.annotation.Validated;
import org.springframework.validation.beanvalidation.MethodValidationPostProcessor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class MethodValidationUT {

    @Test
    public void validatesInterfaceParametersBeforeExecutingHandler() {

        try (final var context = new AnnotationConfigApplicationContext(TestConfiguration.class)) {

            final var command = context.getBean(SampleCommand.class);

            assertEquals(1, context.getBeansOfType(MethodValidationPostProcessor.class).size());
            assertThrows(ConstraintViolationException.class, () -> command.execute(null));
            assertThrows(ConstraintViolationException.class, () -> command.execute(new Input(" ")));
            assertEquals(0, command.calls());

            assertEquals("valid", command.execute(new Input("valid")));
            assertEquals(1, command.calls());
        }
    }

    public interface SampleCommand {

        String execute(@NotNull @Valid Input input);

        int calls();

    }

    public record Input(@NotBlank String name) { }

    @Validated
    public static class SampleCommandHandler implements SampleCommand {

        private int calls;

        @Override
        public String execute(final Input input) {

            this.calls++;

            return input.name();
        }

        @Override
        public int calls() {

            return this.calls;
        }

    }

    @Configuration(proxyBeanMethods = false)
    @Import(MiscConfiguration.class)
    public static class TestConfiguration {

        @Bean
        public SampleCommand sampleCommand() {

            return new SampleCommandHandler();
        }

    }

}

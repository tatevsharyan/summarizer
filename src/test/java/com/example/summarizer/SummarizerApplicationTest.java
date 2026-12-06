package com.example.summarizer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.example.summarizer.validate.Validator;

@SpringBootTest
class SummarizerApplicationTest {

    @Autowired
    private Validator validator;

    @Test
    void contextStartsAndWiresTheValidator() {
        assertThat(validator).isNotNull();
    }
}

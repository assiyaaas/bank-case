package com.example.bankcase;

import com.example.bankcase.config.BankCaseManagementApplication;
import com.example.bankcase.config.CaseService;
import com.example.bankcase.domain.CaseId;
import com.example.bankcase.domain.CaseNumber;
import com.example.bankcase.domain.DuplicateCase;
import com.example.bankcase.persistence.CaseJpa;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(classes = BankCaseManagementApplication.class)
class CaseDatabaseTest {

    @Autowired
    private CaseService service;

    @Autowired
    private CaseJpa cases;

    @Autowired
    private JdbcTemplate jdbc;

    private final CaseNumber number = new CaseNumber("CASE-001");

    @BeforeEach
    void cleanDatabase() {
        jdbc.update("DELETE FROM bank_case");
    }

    @Test
    void secondStatementRollsBack() {
        assertThrows(DuplicateCase.class, () -> service.insertTwice(number));

        assertEquals(0, cases.count(number));
    }

    @Test
    void secondRequestKeepsTheFirst() {
        service.register(CaseId.newId(), number, "Card blocked");

        assertThrows(DuplicateCase.class,
                () -> service.register(CaseId.newId(), number, "Card blocked again"));

        assertEquals(1, cases.count(number));
    }
}

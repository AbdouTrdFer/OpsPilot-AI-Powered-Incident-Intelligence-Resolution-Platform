package com.opspilot.persistence;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;

/** The persistence contract on the default test database: H2 unless OPSPILOT_TEST_DB_URL says otherwise. */
@SpringBootTest(webEnvironment = WebEnvironment.NONE)
class DefaultDatabasePersistenceTests extends PersistenceContractTests {
}

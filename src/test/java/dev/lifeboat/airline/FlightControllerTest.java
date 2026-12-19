package dev.lifeboat.airline;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@WebMvcTest(FlightController.class)
@Import(AirlineConfig.class)
class FlightControllerTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private Airline airline;

    @Test
    void listsEveryFlightInDepartureOrderWithItsBookedPassengers() throws Exception {
        MvcTestResult result = mvc.get().uri("/api/flights").exchange();

        assertThat(result).hasStatusOk();
        List<Map<String, Object>> flights = JsonPath.read(result.getResponse().getContentAsString(), "$[*]");

        assertThat(flights).hasSize(60);
        assertThat(flights)
                .extracting(flight -> LocalDateTime.parse((String) flight.get("departure")))
                .isSorted();
        assertThat(flights).allSatisfy(flight -> assertThat(flight.get("booked"))
                .as("booked on %s", flight.get("number"))
                .isEqualTo(airline.passengersOn((String) flight.get("number")).size()));
        assertThat(flights.stream().mapToInt(flight -> (Integer) flight.get("booked")).sum()).isEqualTo(9_000);
    }
}

package com.careerradar.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class CvApiTest extends PruebaApi {

    @Test
    void statusListsEveryCvAndWhatIsMissing() throws Exception {
        Files.writeString(Path.of(CARPETA_CVS, "CV_Dev_ES.pdf"), "%PDF-1.7 test");
        Files.writeString(Path.of(CARPETA_CVS, "CV_IT_ES.pdf"), "not a pdf");
        getUrl("/api/cvs")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)))
                .andExpect(jsonPath("$[?(@.file == 'CV_Dev_ES.pdf')].available").value(true))
                .andExpect(jsonPath("$[?(@.file == 'CV_IT_ES.pdf')].problem").value("NO_ES_PDF"))
                .andExpect(jsonPath("$[?(@.file == 'CV_Dev_EN.pdf')].problem").value("FALTA"));
    }

    @Test
    void servesTheFileUnchangedInlineOrAsDownload() throws Exception {
        byte[] pdf = "%PDF-1.7 exact bytes".getBytes();
        Files.write(Path.of(CARPETA_CVS, "CV_Dev_ES.pdf"), pdf);

        getUrl("/api/cvs/CV_Dev_ES.pdf")
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(content().bytes(pdf))
                .andExpect(header().string("Content-Disposition", containsString("inline")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        getUrl("/api/cvs/CV_Dev_ES.pdf?download=true")
                .andExpect(header().string("Content-Disposition", containsString("attachment")));
    }

    @Test
    void onlyTheStaticCvNamesAreServed() throws Exception {
        Files.writeString(Path.of(CARPETA_CVS, "otro.pdf"), "%PDF-1.7");
        getUrl("/api/cvs/otro.pdf").andExpect(status().isNotFound());
        getUrl("/api/cvs/..%2Fpom.xml").andExpect(status().isNotFound());
        getUrl("/api/cvs/CV_Dev_EN.pdf").andExpect(status().isNotFound()); // allowed name but missing
    }
}

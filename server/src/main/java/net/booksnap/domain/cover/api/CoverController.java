package net.booksnap.domain.cover.api;

import net.booksnap.domain.cover.Cover;
import net.booksnap.domain.cover.service.CoverService;
import net.booksnap.domain.demo.DemoProperties;
import net.booksnap.domain.openlibrary.service.OpenLibraryCoverImporter;
import net.booksnap.exception.cover.CoverChangeRefusedException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;

@RestController
@Validated
@RequestMapping("api/v1/covers")
public class CoverController {

    private final CoverService coverService;
    private final OpenLibraryCoverImporter openLibraryCoverImporter;
    private final DemoProperties demoProperties;

    public CoverController(CoverService coverService, OpenLibraryCoverImporter openLibraryCoverImporter,
                           DemoProperties demoProperties) {
        this.coverService = coverService;
        this.openLibraryCoverImporter = openLibraryCoverImporter;
        this.demoProperties = demoProperties;
    }

    @PostMapping
    @ResponseStatus(code = HttpStatus.CREATED)
    public void uploadCoverImage(@RequestBody byte[] imageData,
                                 @RequestParam String isbn,
                                 @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType) {
        // Refused here and not in CoverService: the Open Library import stores its cover
        // through the same service method, and demo mode keeps that path open.
        if (demoProperties.enabled()) {
            throw new CoverChangeRefusedException();
        }
        coverService.uploadCoverImage(imageData, contentType, isbn);
    }

    /**
     * The server fetches the image itself, so a cover stored here is known to come from
     * Open Library. A book Open Library has no cover for is not an error: 204.
     */
    @PostMapping("/open-library")
    public ResponseEntity<Void> importOpenLibraryCover(@RequestParam(defaultValue = "") String isbn) {
        boolean stored = openLibraryCoverImporter.importCover(isbn);
        return ResponseEntity.status(stored ? HttpStatus.CREATED : HttpStatus.NO_CONTENT).build();
    }

    @GetMapping("/{isbn}")
    public ResponseEntity<byte[]> getCoverImage(@PathVariable String isbn, WebRequest request) {
        Cover cover = coverService.getCoverImage(isbn);

        String eTag = eTagOf(cover);
        if (eTag != null && request.checkNotModified(eTag)) {
            return null;
        }

        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(cover.getContentType()))
                .cacheControl(CacheControl.noCache());

        if (eTag != null) {
            response.eTag(eTag);
        }

        return response.body(cover.getImage());
    }

    private String eTagOf(Cover cover) {
        // Rows inserted outside JPA (the one-off BunnyCDN import) may have no audit timestamp.
        return cover.getLastModifiedDate() == null ? null : "\"" + cover.getLastModifiedDate() + "\"";
    }
}

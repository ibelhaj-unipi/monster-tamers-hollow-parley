package it.unipi.monstertamers.collectionservice.collection;

import java.nio.file.Path;
import java.util.UUID;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Validated
@RestController
@RequestMapping("/api/v1/species")
public class SpeciesController {
	private static final Path IMAGE_DIRECTORY = Path.of("static", "catalogue");
	private final SpeciesCatalogueService service;

	public SpeciesController(SpeciesCatalogueService service) { this.service = service; }

	@GetMapping
	public SpeciesCatalogueService.SpeciesPage list(@RequestParam @Min(1) int limit,
			@RequestParam(required = false) @Size(max = 64) String cursor) {
		return service.list(limit, cursor);
	}

	@GetMapping("/{id}")
	public SpeciesDtos.SpeciesView details(@PathVariable("id") UUID speciesId) { return service.get(speciesId); }

	@GetMapping("/{id}/image")
	public ResponseEntity<Resource> image(@PathVariable("id") UUID speciesId) {
		String reference = service.getEntity(speciesId).getImageReference();
		if (reference == null || !reference.matches("catalogue/[a-z0-9-]{1,80}\\.svg")) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Species image not found");
		}
		Path path = IMAGE_DIRECTORY.resolve(reference.substring("catalogue/".length())).normalize();
		if (!path.startsWith(IMAGE_DIRECTORY)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Species image not found");
		Resource resource = new ClassPathResource(path.toString().replace('\\', '/'));
		if (!resource.exists() || !resource.isReadable()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Species image not found");
		return ResponseEntity.ok().contentType(MediaType.parseMediaType("image/svg+xml"))
				.cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(1)).cachePublic())
				.header("X-Content-Type-Options", "nosniff").body(resource);
	}

}

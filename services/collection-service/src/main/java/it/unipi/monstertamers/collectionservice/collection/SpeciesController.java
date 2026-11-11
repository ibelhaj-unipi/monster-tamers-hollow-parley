package it.unipi.monstertamers.collectionservice.collection;

import java.nio.file.Path;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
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
	private final CollectionService service;

	public SpeciesController(CollectionService service) { this.service = service; }

	@GetMapping
	public SpeciesPage list(@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		Page<CollectionDtos.SpeciesView> result = service.catalogue(page, size);
		return new SpeciesPage(result.getContent(), result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
	}

	@GetMapping("/{id}")
	public CollectionDtos.SpeciesView details(@PathVariable UUID id) { return service.species(id); }

	@GetMapping("/{id}/image")
	public ResponseEntity<Resource> image(@PathVariable UUID id) {
		String reference = service.speciesEntity(id).getImageReference();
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

	public record SpeciesPage(java.util.List<CollectionDtos.SpeciesView> items, int page, int size, long totalElements, int totalPages) { }
}

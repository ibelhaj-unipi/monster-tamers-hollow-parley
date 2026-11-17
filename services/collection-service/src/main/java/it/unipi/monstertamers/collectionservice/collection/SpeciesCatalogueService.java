package it.unipi.monstertamers.collectionservice.collection;

import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.config.CatalogueLimits;
import it.unipi.monstertamers.collectionservice.persistence.Species;
import it.unipi.monstertamers.collectionservice.persistence.SpeciesRepository;

@Service
public class SpeciesCatalogueService {
	private final SpeciesRepository species;
	private final CatalogueLimits limits;

	public SpeciesCatalogueService(SpeciesRepository species, CatalogueLimits limits) {
		this.species = species;
		this.limits = limits;
	}

	@Transactional(readOnly = true)
	public SpeciesPage list(int limit, String cursor) {
		if (limit < 1 || limit > limits.maxLimit()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
		UUID after = cursor == null ? null : decodeCursor(cursor);
		var pageable = org.springframework.data.domain.PageRequest.of(0, limit + 1);
		List<Species> rows = after == null
				? species.findAllByOrderByIdAsc(pageable)
				: species.findByIdGreaterThanOrderByIdAsc(after, pageable);
		boolean hasMore = rows.size() > limit;
		List<SpeciesDtos.SpeciesView> items = rows.stream().limit(limit).map(SpeciesDtos.SpeciesView::from).toList();
		String next = hasMore ? encodeCursor(items.get(items.size() - 1).speciesId()) : null;
		return new SpeciesPage(items, next);
	}

	@Transactional(readOnly = true)
	public SpeciesDtos.SpeciesView get(UUID id) {
		return species.findById(id).map(SpeciesDtos.SpeciesView::from)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND"));
	}

	@Transactional(readOnly = true)
	public Species getEntity(UUID id) {
		return species.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND"));
	}

	public static String encodeCursor(UUID id) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(ByteBuffer.allocate(16)
				.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array());
	}

	private UUID decodeCursor(String cursor) {
		try {
			if (cursor.length() > 64) throw new IllegalArgumentException();
			byte[] bytes = Base64.getUrlDecoder().decode(cursor);
			if (bytes.length != 16) throw new IllegalArgumentException();
			ByteBuffer buffer = ByteBuffer.wrap(bytes);
			return new UUID(buffer.getLong(), buffer.getLong());
		} catch (IllegalArgumentException exception) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
		}
	}

	public record SpeciesPage(List<SpeciesDtos.SpeciesView> items, String nextCursor) { }
}

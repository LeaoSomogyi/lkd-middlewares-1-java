package br.com.leaosomogyi.lkd.middlewares.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import br.com.leaosomogyi.lkd.middlewares.domain.Product;
import br.com.leaosomogyi.lkd.middlewares.dto.ProductMapper;
import br.com.leaosomogyi.lkd.middlewares.dto.ProductRequest;
import br.com.leaosomogyi.lkd.middlewares.dto.ProductResponse;
import br.com.leaosomogyi.lkd.middlewares.repository.ProductRepository;

/**
 * Regras de negócio do catálogo. Não conhece HTTP: só fala em DTOs e lança
 * {@link ProductNotFoundException} quando precisa.
 */
@Service
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);

    private final ProductRepository repository;

    public ProductService(ProductRepository repository) {
        this.repository = repository;
    }

    public List<ProductResponse> findAll() {
        return repository.findAll().stream()
                .map(ProductMapper::toResponse)
                .toList();
    }

    public ProductResponse findById(String id) {
        return ProductMapper.toResponse(load(id));
    }

    public ProductResponse create(ProductRequest request) {
        // O BSON date guarda milissegundos; truncamos já aqui para a resposta do POST ser igual
        // ao que um GET (Java ou .NET) vai ler depois.
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Product saved = repository.save(ProductMapper.toNewEntity(request, now));
        log.info("Product created id={} sku={}", saved.getId(), saved.getSku());
        return ProductMapper.toResponse(saved);
    }

    public ProductResponse update(String id, ProductRequest request) {
        Product product = load(id);
        ProductMapper.copyInto(request, product);
        Product saved = repository.save(product);
        log.info("Product updated id={}", saved.getId());
        return ProductMapper.toResponse(saved);
    }

    public void delete(String id) {
        if (!ObjectId.isValid(id) || !repository.existsById(id)) {
            throw new ProductNotFoundException(id);
        }
        repository.deleteById(id);
        log.info("Product deleted id={}", id);
    }

    private Product load(String id) {
        // Id que nem é ObjectId -> 404 (mesmo comportamento do repo .NET).
        if (!ObjectId.isValid(id)) {
            throw new ProductNotFoundException(id);
        }
        return repository.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
    }
}

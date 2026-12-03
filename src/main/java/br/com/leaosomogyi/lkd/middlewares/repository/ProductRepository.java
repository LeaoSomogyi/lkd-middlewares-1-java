package br.com.leaosomogyi.lkd.middlewares.repository;

import org.springframework.data.mongodb.repository.MongoRepository;

import br.com.leaosomogyi.lkd.middlewares.domain.Product;

/**
 * Repository do catálogo.
 * <p>
 * Escolha idiomática do Spring: a interface estende {@link MongoRepository} e o Spring Data gera a
 * implementação MongoDB em tempo de execução. O service depende apenas desta interface, exatamente
 * como o {@code IProductRepository} do lado .NET (lá a implementação com {@code MongoDB.Driver} é
 * escrita à mão).
 */
public interface ProductRepository extends MongoRepository<Product, String> {
}

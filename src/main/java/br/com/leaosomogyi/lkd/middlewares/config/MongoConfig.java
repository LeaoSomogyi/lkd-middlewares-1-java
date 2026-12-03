package br.com.leaosomogyi.lkd.middlewares.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.core.convert.DefaultMongoTypeMapper;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;

/**
 * Ajuste do mapeamento Mongo para que o documento fique IDÊNTICO ao gravado pelo app .NET.
 * <p>
 * Por padrão o Spring Data grava um campo extra {@code _class} com o nome da classe Java (para
 * suportar polimorfismo na leitura). Aqui não há herança, e o mesmo documento é lido pelo .NET, então
 * desligamos: {@code DefaultMongoTypeMapper(null)} = "não grave a chave de tipo".
 * <p>
 * {@link ObjectProvider} deixa a classe tolerante a contextos sem Mongo (ex.: test slices).
 */
@Configuration(proxyBeanMethods = false)
public class MongoConfig {

    public MongoConfig(ObjectProvider<MappingMongoConverter> converter) {
        converter.ifAvailable(c -> c.setTypeMapper(new DefaultMongoTypeMapper(null)));
    }
}

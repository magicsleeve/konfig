package io.github.magicsleeve.konfig.schema;

public sealed interface TemplateNode permits TemplateObject, TemplateCollection, TemplateMap, TemplateScalar {
}

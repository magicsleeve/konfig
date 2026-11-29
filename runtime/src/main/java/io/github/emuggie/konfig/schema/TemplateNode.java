package io.github.emuggie.konfig.schema;

public sealed interface TemplateNode permits TemplateObject, TemplateCollection, TemplateMap, TemplateScalar {
}

package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.schema.TemplateCollection;
import io.github.magicsleeve.konfig.schema.TemplateMap;
import io.github.magicsleeve.konfig.schema.TemplateNode;
import io.github.magicsleeve.konfig.schema.TemplateObject;

record TemplatePath(TemplateNode node, String canonicalPath) {

    static TemplatePath resolve(TemplateNode root, String path) {
        if (root == null || path == null || path.isEmpty()) {
            return null;
        }
        return resolve(root, path, "");
    }

    private static TemplatePath resolve(TemplateNode node, String remaining, String canonical) {
        if (node instanceof TemplateObject object) {
            TemplateNode literal = object.fields().get(remaining);
            if (literal != null) {
                return new TemplatePath(literal, join(canonical, remaining));
            }
            int separator = remaining.indexOf('.');
            if (separator < 0) {
                return null;
            }
            String segment = remaining.substring(0, separator);
            TemplateNode child = object.fields().get(segment);
            if (child == null) {
                return null;
            }
            return resolve(child, remaining.substring(separator + 1), join(canonical, segment));
        }
        if (node instanceof TemplateMap map) {
            int separator = remaining.indexOf('.');
            String entryPath = join(canonical, TemplateMap.KEY);
            if (separator < 0) {
                return new TemplatePath(map.value(), entryPath);
            }
            return resolve(map.value(), remaining.substring(separator + 1), entryPath);
        }
        if (node instanceof TemplateCollection collection) {
            int separator = remaining.indexOf('.');
            String segment = separator < 0 ? remaining : remaining.substring(0, separator);
            if (!isIndex(segment)) {
                return null;
            }
            String elementPath = canonical + "[]";
            if (separator < 0) {
                return new TemplatePath(collection.element(), elementPath);
            }
            return resolve(collection.element(), remaining.substring(separator + 1), elementPath);
        }
        return null;
    }

    private static String join(String canonical, String segment) {
        return canonical.isEmpty() ? segment : canonical + "." + segment;
    }

    private static boolean isIndex(String segment) {
        return !segment.isEmpty() && segment.chars().allMatch(Character::isDigit);
    }
}

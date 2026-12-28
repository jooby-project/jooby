/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package io.jooby.internal;

import static java.util.Optional.ofNullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.function.BiConsumer;

import org.jspecify.annotations.Nullable;

import io.jooby.FileUpload;
import io.jooby.value.ConversionHint;
import io.jooby.value.Value;
import io.jooby.value.ValueFactory;

public class HashValue implements Value {
  protected static final Map<String, Value> EMPTY = Map.of();

  /** Any number of this length fits in a long. */
  private static final int MAX_INDEX_LENGTH = 18;

  /** Order indexes by number, so <code>[2]</code> comes before <code>[10]</code>. */
  private static final Comparator<String> INDEX_ORDER =
      Comparator.comparingLong(HashValue::index).thenComparing(Comparator.naturalOrder());

  protected final ValueFactory factory;
  protected Map<String, Value> hash = EMPTY;
  private final String name;
  private boolean arrayLike;

  public HashValue(ValueFactory factory, String name) {
    this.factory = factory;
    this.name = name;
  }

  protected HashValue(ValueFactory factory) {
    this.factory = factory;
    this.name = null;
  }

  @Override
  public String name() {
    return name;
  }

  public void put(String path, String value) {
    put(path, List.of(value));
  }

  public void put(String path, Value node) {
    put(
        path,
        (name, scope) -> {
          var existing = scope.get(name);
          if (existing == null) {
            scope.put(name, node);
          } else {
            ArrayValue list;
            if (existing instanceof ArrayValue) {
              list = (ArrayValue) existing;
            } else {
              list = new ArrayValue(factory, name).add(existing);
              scope.put(name, list);
            }
            list.add(node);
          }
        });
  }

  public void put(String path, Collection<String> values) {
    put(
        path,
        (name, scope) -> {
          for (var value : values) {
            var existing = scope.get(name);
            if (existing == null) {
              scope.put(name, new SingleValue(factory, name, value));
            } else {
              ArrayValue list;
              if (existing instanceof ArrayValue) {
                list = (ArrayValue) existing;
              } else {
                list = new ArrayValue(factory, name).add(existing);
                scope.put(name, list);
              }
              list.add(value);
            }
          }
        });
  }

  private void put(String path, BiConsumer<String, Map<String, Value>> consumer) {
    // Locate node:
    var nameStart = 0;
    var nameEnd = path.length();
    var target = this;
    for (var i = nameStart; i < nameEnd; i++) {
      var ch = path.charAt(i);
      if (ch == '.') {
        var name = path.substring(nameStart, i);
        nameStart = i + 1;
        target = target.getOrCreateScope(name);
      } else if (ch == '[') {
        if (nameStart < i) {
          var name = path.substring(nameStart, i);
          target = target.getOrCreateScope(name);
        }
        nameStart = i + 1;
      } else if (ch == ']') {
        if (i + 1 < nameEnd) {
          var name = path.substring(nameStart, i);
          if (isNumber(name)) {
            target.useIndexes();
          }
          nameStart = i + 1;
          target = target.getOrCreateScope(name);
        } else {
          nameEnd = i;
        }
      }
    }
    var key = path.substring(nameStart, nameEnd);
    if (isNumber(key)) {
      target.useIndexes();
    }
    // Final node
    consumer.accept(key, target.hash());
  }

  private void useIndexes() {
    if (hash instanceof TreeMap) {
      return;
    }
    this.arrayLike = true;
    var ordered = new TreeMap<String, Value>(INDEX_ORDER);
    if (hash != EMPTY) {
      ordered.putAll(hash);
      hash.clear();
    }
    this.hash = ordered;
  }

  /**
   * Index as number. The empty index goes first. A name, or an index too long to be one, goes last.
   * The length is checked first, so a huge key is never read as a number.
   */
  private static long index(String key) {
    if (key.isEmpty()) {
      return -1;
    }
    return key.length() <= MAX_INDEX_LENGTH && isNumber(key) ? Long.parseLong(key) : Long.MAX_VALUE;
  }

  private static boolean isNumber(String value) {
    for (int i = 0; i < value.length(); i++) {
      if (!Character.isDigit(value.charAt(i))) {
        return false;
      }
    }
    return true;
  }

  protected Map<String, Value> hash() {
    if (hash == EMPTY) {
      hash = new LinkedHashMap<>();
    }
    return hash;
  }

  /*package*/ HashValue getOrCreateScope(String name) {
    return (HashValue) hash().computeIfAbsent(name, k -> new HashValue(factory, k));
  }

  public Value get(String name) {
    var value = hash.get(name);
    if (value == null) {
      return new MissingValue(factory, scope(name));
    }
    return value;
  }

  @Override
  public Value getOrDefault(String name, String defaultValue) {
    var value = hash.get(name);
    if (value == null) {
      return Value.value(factory, name, defaultValue);
    }
    return value;
  }

  private String scope(String name) {
    return this.name == null ? name : this.name + "." + name;
  }

  @Override
  public Value get(int index) {
    return get(Integer.toString(index));
  }

  public int size() {
    return hash.size();
  }

  @Override
  public String value() {
    var joiner = new StringJoiner("&");
    hash.forEach((k, v) -> {
      for (var value : v) {
        var str =
            value instanceof FileUpload ? ((FileUpload) value).getFileName() : value.toString();
        joiner.add(k + "=" + str);
      }
    });
    return joiner.toString();
  }

  @Override
  public Iterator<Value> iterator() {
    return hash.values().iterator();
  }

  @Override
  public List<String> toList() {
    return toList(String.class);
  }

  @Override
  public Set<String> toSet() {
    return toSet(String.class);
  }

  @Override
  public <T> List<T> toList(Class<T> type) {
    return toCollection(type, new ArrayList<>());
  }

  @Override
  public <T> Set<T> toSet(Class<T> type) {
    return toCollection(type, new LinkedHashSet<>());
  }

  @Override
  public <T> Optional<T> toOptional(Class<T> type) {
    if (hash.isEmpty()) {
      return Optional.empty();
    }
    return ofNullable(toNullable(type));
  }

  @Override
  public <T> T to(Class<T> type) {
    return factory.convert(type, this);
  }

  @Nullable @Override
  public <T> T toNullable(Class<T> type) {
    return toNullable(factory, type);
  }

  private <T> T toNullable(ValueFactory factory, Class<T> type) {
    return factory.convert(type, this, ConversionHint.Nullable);
  }

  @Override
  public Map<String, List<String>> toMultimap() {
    var result = new LinkedHashMap<String, List<String>>(hash.size());
    var entries = hash.entrySet();
    for (var entry : entries) {
      var value = entry.getValue();
      value
          .toMultimap()
          .forEach((k, v) -> {
            result.put(scope(k), v);
          });
    }
    return result;
  }

  @Override
  public String toString() {
    return hash.toString();
  }

  public void put(Map<String, Collection<String>> headers) {
    for (var entry : headers.entrySet()) {
      put(entry.getKey(), entry.getValue());
    }
  }

  private <T, C extends Collection<T>> C toCollection(Class<T> type, C collection) {
    if (!hash.isEmpty()) {
      if (arrayLike) {
        // indexes access, treat like a list
        for (Map.Entry<String, Value> e : hash.entrySet()) {
          if (e.getKey().chars().allMatch(Character::isDigit)) {
            // put only [index] where index is a number
            if (e.getValue() instanceof HashValue node) {
              addItem(factory, node, type, collection);
            } else {
              ofNullable(e.getValue().toNullable(type)).ifPresent(collection::add);
            }
          }
        }
      } else {
        addItem(factory, this, type, collection);
      }
    }
    return collection;
  }

  private static <T> void addItem(
      ValueFactory factory, HashValue node, Class<T> type, Collection<T> container) {
    var item = node.toNullable(factory, type);
    if (item != null) {
      container.add(item);
    }
  }
}

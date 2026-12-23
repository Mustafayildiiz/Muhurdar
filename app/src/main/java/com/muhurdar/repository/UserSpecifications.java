package com.muhurdar.repository;

import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/** Filters and ordering of the user lists. */
public final class UserSpecifications {

  /** The default collation may sort by code point, which puts Turkish letters after "z". */
  private static final String TURKISH_COLLATION = "\"tr-x-icu\"";

  private static final String TURKISH_LETTERS = "İIıÇçĞğÖöŞşÜüÂâÎîÛû";
  private static final String PLAIN_LETTERS = "iiiccggoossuuaaiiuu";
  private static final char ESCAPE = '\\';

  private UserSpecifications() {}

  /**
   * Finds the text in the user name or full name. Case and Turkish letters are folded on both
   * sides, so "yilmaz", "YILMAZ" and "yılmaz" find the same people.
   */
  public static Specification<User> containsText(String text) {
    String pattern = "%" + escape(fold(text)) + "%";
    return (root, query, cb) ->
        cb.or(
            cb.like(folded(cb, root.get("username")), pattern, ESCAPE),
            cb.like(folded(cb, root.get("fullName")), pattern, ESCAPE));
  }

  public static Specification<User> hasRole(Role role) {
    return (root, query, cb) -> {
      Subquery<Long> holders = query.subquery(Long.class);
      Root<User> holder = holders.from(User.class);
      Join<User, RoleEntity> roles = holder.join("roles");
      holders.select(holder.get("id")).where(cb.equal(roles.get("name"), role));
      return root.get("id").in(holders);
    };
  }

  public static Specification<User> isActive(boolean active) {
    return (root, query, cb) -> cb.equal(root.get("active"), active);
  }

  public static Specification<User> hasId(Long id) {
    return (root, query, cb) -> cb.equal(root.get("id"), id);
  }

  /** Adds the ordering to a filter; names are compared by the rules of the Turkish alphabet. */
  public static Specification<User> sorted(Specification<User> filter, Sort sort) {
    return (root, query, cb) -> {
      List<Order> orders = new ArrayList<>();
      for (Sort.Order order : sort) {
        Expression<?> value =
            "fullName".equals(order.getProperty())
                ? ((HibernateCriteriaBuilder) cb).collate(root.get("fullName"), TURKISH_COLLATION)
                : root.get(order.getProperty());
        orders.add(order.isAscending() ? cb.asc(value) : cb.desc(value));
      }
      // Equal names would otherwise move between the pages.
      orders.add(cb.asc(root.get("id")));
      query.orderBy(orders);
      return filter.toPredicate(root, query, cb);
    };
  }

  private static Expression<String> folded(CriteriaBuilder cb, Expression<String> value) {
    return cb.lower(
        cb.function(
            "translate",
            String.class,
            value,
            cb.literal(TURKISH_LETTERS),
            cb.literal(PLAIN_LETTERS)));
  }

  private static String fold(String text) {
    StringBuilder folded = new StringBuilder(text.length());
    for (char letter : text.toCharArray()) {
      int index = TURKISH_LETTERS.indexOf(letter);
      folded.append(index < 0 ? letter : PLAIN_LETTERS.charAt(index));
    }
    return folded.toString().toLowerCase(Locale.ROOT);
  }

  private static String escape(String text) {
    return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }
}

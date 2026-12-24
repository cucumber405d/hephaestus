package de.ibikus.appa.hephaestus.advisor.workshop.adapter.out.postgres;

import de.ibikus.appa.hephaestus.advisor.workshop.application.port.out.Workshop;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.BasketChange;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.BasketLine;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.Category;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.Item;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.ItemNotFoundException;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.ItemQuery;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.OfferChangedException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class JdbcWorkshop implements Workshop {

    private final JdbcClient jdbc;

    JdbcWorkshop(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** strpos and not like: "hammer" has to be found inside "Schmiedehammer", and % in a text stays a character. */
    @Override
    public List<Item> find(ItemQuery query) {
        if (query.hasText() && query.words().isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        select i.* from item i
                        cross join lateral (
                            select coalesce(sum((strpos(lower(i.name), w) > 0)::int * 2
                                              + (strpos(lower(i.description), w) > 0)::int), 0) as hits
                            from unnest(:words::text[]) as w) score
                        where (not :hasText or score.hits > 0)
                          and (:category::text is null or i.category = :category)
                          and (:maxPrice::numeric is null or i.price <= :maxPrice)
                        order by score.hits desc, i.name
                        limit :limit
                        """)
                .param("words", query.words().toArray(String[]::new))
                .param("hasText", query.hasText())
                .param(
                        "category",
                        query.category() == null ? null : query.category().name())
                .param("maxPrice", query.maxPrice())
                .param("limit", query.limit())
                .query(JdbcWorkshop::item)
                .list();
    }

    @Override
    public Optional<Item> item(String id) {
        return jdbc.sql("select * from item where id = :id")
                .param("id", id)
                .query(JdbcWorkshop::item)
                .optional();
    }

    @Override
    @Transactional
    public void put(BasketChange change) {
        // The lock on the item puts parallel changes in a row: each sees what the one before has written
        var item = jdbc.sql("select * from item where id = :id for update")
                .param("id", change.itemId())
                .query(JdbcWorkshop::item)
                .optional()
                .orElseThrow(() -> new ItemNotFoundException(change.itemId()));
        if (exists(change.changeId())) {
            return;
        }
        if (item.price().compareTo(change.expectedPrice()) != 0) {
            throw new OfferChangedException(item, "The price is now " + item.price() + " EUR");
        }
        int wanted = inBasket(change.basketId(), item.id()) + change.quantity();
        if (wanted > item.stock()) {
            throw new OfferChangedException(item, "Only " + item.stock() + " in stock");
        }
        jdbc.sql("""
                        insert into basket_change (change_id, basket_id, item_id, quantity)
                        values (:change, :basket, :item, :quantity)
                        """)
                .param("change", change.changeId())
                .param("basket", change.basketId())
                .param("item", item.id())
                .param("quantity", change.quantity())
                .update();
    }

    @Override
    public List<BasketLine> basket(UUID basketId) {
        return jdbc.sql("""
                        select i.*, sum(c.quantity) as quantity from basket_change c join item i on i.id = c.item_id
                        where c.basket_id = :basket group by i.id order by min(c.at)
                        """)
                .param("basket", basketId)
                .query((row, number) -> new BasketLine(item(row, number), row.getInt("quantity")))
                .list();
    }

    private boolean exists(UUID changeId) {
        return jdbc.sql("select exists(select 1 from basket_change where change_id = :id)")
                .param("id", changeId)
                .query(Boolean.class)
                .single();
    }

    private int inBasket(UUID basketId, String itemId) {
        return jdbc.sql(
                        "select coalesce(sum(quantity), 0) from basket_change where basket_id = :basket and item_id = :item")
                .param("basket", basketId)
                .param("item", itemId)
                .query(Integer.class)
                .single();
    }

    private static Item item(ResultSet row, int number) throws SQLException {
        return new Item(
                row.getString("id"),
                row.getString("name"),
                Category.valueOf(row.getString("category")),
                row.getString("description"),
                row.getBigDecimal("price"),
                row.getInt("stock"));
    }
}

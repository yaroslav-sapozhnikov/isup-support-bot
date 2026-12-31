package ru.erdc.isup.supportbot.message.model;

import ru.erdc.isup.supportbot.message.model.id.MessageSourceId;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Проверенная дословная цитата из фрагмента, фактически переданного генератору. */
@Entity
@Table(name = "message_source", schema = "support_bot")
@IdClass(MessageSourceId.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MessageSource {

    /** BOT-ответ, которому принадлежит источник. */
    @Id
    @Column(name = "message_id", nullable = false)
    private UUID messageId;

    /** Исходный фрагмент документа. */
    @Id
    @Column(name = "chunk_id", nullable = false)
    private UUID chunkId;

    /** Ранг кандидата в точном поиске. */
    @Column(nullable = false)
    private int rank;

    /** Сохранённое косинусное сходство кандидата. */
    @Column(nullable = false, precision = 8, scale = 6)
    private BigDecimal similarity;

    /** Дословная подстрока content исходного фрагмента. */
    @Column(nullable = false, columnDefinition = "text")
    private String quote;
}

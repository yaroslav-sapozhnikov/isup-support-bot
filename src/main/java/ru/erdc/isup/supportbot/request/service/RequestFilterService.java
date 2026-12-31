package ru.erdc.isup.supportbot.request.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;
import ru.erdc.isup.supportbot.request.model.Request;
import ru.erdc.isup.supportbot.request.model.record.RequestCriteria;
import ru.erdc.isup.supportbot.request.repository.RequestRepository;

/** Формирует и выполняет запрос списка обращений по необязательным критериям. */
@Service
@RequiredArgsConstructor
public class RequestFilterService {
    private final RequestRepository requestRepository;

    /**
     * Возвращает подтверждённые обращения в стабильном порядке создания.
     * @param criteria Необязательные тип и статус.
     * @return Отфильтрованные обращения.
     */
    public List<Request> findAll(RequestCriteria criteria) {
        Specification<Request> specification = (root, query, criteriaBuilder) ->
                criteriaBuilder.notEqual(root.get("status"), RequestStatus.FORMING);
        if (criteria.type() != null) {
            specification = specification.and((root, query, criteriaBuilder) ->
                    criteriaBuilder.equal(root.get("requestType"), criteria.type()));
        }
        if (criteria.status() != null) {
            specification = specification.and((root, query, criteriaBuilder) ->
                    criteriaBuilder.equal(root.get("status"), criteria.status()));
        }
        return requestRepository.findAll(specification, Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id")));
    }
}

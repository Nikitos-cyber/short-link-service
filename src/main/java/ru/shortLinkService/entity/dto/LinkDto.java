package ru.shortLinkService.entity.dto;

import ru.shortLinkService.entity.LinkRelation;

import java.util.HashSet;
import java.util.Set;

public class LinkDto {

    private final Set<LinkRelation> linkRelations;
    private final int numberOfReferences;
    private final Set<LinkRelation> linkDeleted;
    private final int numberLinksDeleted;

    public LinkDto(Set<LinkRelation> linkRelations, int numberOfReferences,Set<LinkRelation> linkDeleted, int numberLinksDeleted ) {
        this.linkRelations = new HashSet<>(linkRelations);
        this.numberOfReferences = numberOfReferences;
        this.linkDeleted = new HashSet<>(linkDeleted);
        this.numberLinksDeleted = numberLinksDeleted;
    }

    public int getNumberOfReferences() {
        return numberOfReferences;
    }

    public Set<LinkRelation> getLinkRelations() {
        return new HashSet<>(linkRelations);
    }

    public int getNumberLinksDeleted(){return numberLinksDeleted;}

    public Set<LinkRelation> getLinkDeleted() {return new HashSet<>(linkDeleted);}
}

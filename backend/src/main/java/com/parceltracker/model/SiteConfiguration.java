package com.parceltracker.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "site_configuration")
public class SiteConfiguration {
    @Id
    private boolean id = true;

    @Column(name = "brand_name", nullable = false, length = 80)
    private String brandName = "backhaulin";

    @Column(name = "logo_url", nullable = false, length = 2048)
    private String logoUrl = "";

    @Column(name = "accent_color", nullable = false, length = 7)
    private String accentColor = "#087e83";

    @Column(name = "landing_heading", nullable = false, length = 160)
    private String landingHeading = "Choose your sign-in area.";

    @Column(name = "landing_copy", nullable = false, length = 400)
    private String landingCopy = "Select the portal that matches your Backhaulin account.";

    @Column(name = "workspace_heading", nullable = false, length = 160)
    private String workspaceHeading = "Turn empty legs into loaded returns.";

    @Column(name = "workspace_copy", nullable = false, length = 400)
    private String workspaceCopy = "Plan and coordinate return freight.";

    @Column(name = "footer_message", nullable = false, length = 200)
    private String footerMessage = "Decision support only.";

    @Column(name = "layout_width", nullable = false, length = 8)
    private String layoutWidth = "standard";

    public boolean isId() { return id; }
    public void setId(boolean id) { this.id = id; }
    public String getBrandName() { return brandName; }
    public void setBrandName(String brandName) { this.brandName = brandName; }
    public String getLogoUrl() { return logoUrl; }
    public void setLogoUrl(String logoUrl) { this.logoUrl = logoUrl; }
    public String getAccentColor() { return accentColor; }
    public void setAccentColor(String accentColor) { this.accentColor = accentColor; }
    public String getLandingHeading() { return landingHeading; }
    public void setLandingHeading(String landingHeading) { this.landingHeading = landingHeading; }
    public String getLandingCopy() { return landingCopy; }
    public void setLandingCopy(String landingCopy) { this.landingCopy = landingCopy; }
    public String getWorkspaceHeading() { return workspaceHeading; }
    public void setWorkspaceHeading(String workspaceHeading) { this.workspaceHeading = workspaceHeading; }
    public String getWorkspaceCopy() { return workspaceCopy; }
    public void setWorkspaceCopy(String workspaceCopy) { this.workspaceCopy = workspaceCopy; }
    public String getFooterMessage() { return footerMessage; }
    public void setFooterMessage(String footerMessage) { this.footerMessage = footerMessage; }
    public String getLayoutWidth() { return layoutWidth; }
    public void setLayoutWidth(String layoutWidth) { this.layoutWidth = layoutWidth; }
}

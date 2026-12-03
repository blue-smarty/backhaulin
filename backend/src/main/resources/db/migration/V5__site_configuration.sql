CREATE TABLE site_configuration (
    id boolean PRIMARY KEY DEFAULT true CHECK (id),
    brand_name varchar(80) NOT NULL DEFAULT 'backhaulin',
    logo_url varchar(2048) NOT NULL DEFAULT '',
    accent_color varchar(7) NOT NULL DEFAULT '#087e83' CHECK (accent_color ~ '^#[0-9A-Fa-f]{6}$'),
    landing_heading varchar(160) NOT NULL DEFAULT 'Choose your sign-in area.',
    landing_copy varchar(400) NOT NULL DEFAULT 'Select the portal that matches your Backhaulin account.',
    workspace_heading varchar(160) NOT NULL DEFAULT 'Turn empty legs into loaded returns.',
    workspace_copy varchar(400) NOT NULL DEFAULT 'Plan and coordinate return freight.',
    footer_message varchar(200) NOT NULL DEFAULT 'Decision support only.',
    layout_width varchar(8) NOT NULL DEFAULT 'standard' CHECK (layout_width IN ('standard', 'wide', 'narrow'))
);

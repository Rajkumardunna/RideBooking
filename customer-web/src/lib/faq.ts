import { CONTENT_BY_KEY, FaqTopic, parseFaq } from '../content/siteContent';

/**
 * Built-in FAQ (the default of Admin > Website content > FAQ). The site shows the Admin-edited list through
 * useSiteContent().faq(); the default questions now live in content/siteContent.ts.
 */
export type { FaqTopic };

export const FAQ: FaqTopic[] = parseFaq(CONTENT_BY_KEY['faq.topics'].default) ?? [];

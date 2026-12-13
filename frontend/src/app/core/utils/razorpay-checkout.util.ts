export type CheckoutPlatform = 'desktop' | 'mobile';

export interface PlatformDetectionContext {
  userAgent: string;
  maxTouchPoints?: number;
  userAgentDataMobile?: boolean;
}

export interface RazorpayDisplayConfig {
  blocks: Record<
    string,
    {
      name: string;
      instruments: Array<{
        method: string;
        flows: string[];
      }>;
    }
  >;
  sequence: string[];
  preferences: {
    show_default_blocks: boolean;
  };
}

const MOBILE_UA_PATTERN =
  /Android|webOS|iPhone|iPad|iPod|BlackBerry|IEMobile|Opera Mini|Mobile|Silk/i;

function readBrowserPlatformContext(): PlatformDetectionContext | null {
  if (typeof navigator === 'undefined') {
    return null;
  }
  const navWithHints = navigator as Navigator & {
    userAgentData?: { mobile?: boolean };
  };
  return {
    userAgent: navigator.userAgent ?? '',
    maxTouchPoints: navigator.maxTouchPoints ?? 0,
    userAgentDataMobile: navWithHints.userAgentData?.mobile
  };
}

export function detectCheckoutPlatform(context?: PlatformDetectionContext): CheckoutPlatform {
  const ctx = context ?? readBrowserPlatformContext();
  if (!ctx) {
    return 'desktop';
  }

  if (ctx.userAgentDataMobile === true) {
    return 'mobile';
  }

  if (MOBILE_UA_PATTERN.test(ctx.userAgent)) {
    return 'mobile';
  }

  // iPadOS Safari in "Request Desktop Website" mode reports Macintosh with multi-touch support.
  if (/Macintosh/i.test(ctx.userAgent) && (ctx.maxTouchPoints ?? 0) > 1) {
    return 'mobile';
  }

  return 'desktop';
}

export function isRazorpayTestKey(keyId: string | null | undefined): boolean {
  return typeof keyId === 'string' && keyId.startsWith('rzp_test_');
}

export function buildRazorpayDisplayConfig(
  platform: CheckoutPlatform,
  isTestMode = false
): RazorpayDisplayConfig {
  const isMobile = platform === 'mobile';
  const baseFlow = isMobile ? 'intent' : 'qr';
  const flows = isTestMode ? [baseFlow, 'collect'] : [baseFlow];

  return {
    blocks: {
      upi: {
        name: isMobile ? 'Pay using UPI Apps' : 'Pay using UPI',
        instruments: [
          {
            method: 'upi',
            flows
          }
        ]
      }
    },
    sequence: ['block.upi'],
    preferences: {
      show_default_blocks: true
    }
  };
}

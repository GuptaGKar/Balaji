package com.balaji.provision.ui.i18n

import com.balaji.provision.ui.profile.AppPromotion

/**
 * Hindi copy for the customer app's own interface.
 *
 * Keys are the exact English strings used in the UI. Product names, descriptions,
 * category names, addresses and manager-composed section titles are never listed
 * here: those are store data and must stay exactly as the store wrote them.
 */
internal val HindiStrings: Map<String, String> = mapOf(
    // Navigation and common actions.
    "Home" to "होम",
    "Categories" to "श्रेणियाँ",
    "Orders" to "ऑर्डर",
    "Basket" to "बास्केट",
    "Next" to "आगे",
    "Skip" to "छोड़ें",
    "Start shopping" to "खरीदारी शुरू करें",
    "How to use" to "उपयोग कैसे करें",
    "Shopping list" to "खरीदारी सूची",
    "Clear list" to "सूची साफ़ करें",
    "Add an item" to "सामान जोड़ें",
    "Add another item" to "और सामान जोड़ें",
    "Add to basket" to "बास्केट में जोड़ें",
    "Item" to "सामान",
    "Request" to "अनुरोध करें",
    "Write it, we add it" to "लिखें, हम जोड़ देंगे",
    "Ask us to stock it" to "हमसे स्टॉक करने को कहें",
    "Your list is empty" to "आपकी सूची खाली है",
    "The catalogue is still loading. Your list is safe." to
        "सामान की सूची अभी लोड हो रही है। आपकी सूची सुरक्षित है।",
    "Back" to "वापस",
    "Go back" to "वापस जाएँ",
    "Close" to "बंद करें",
    "Cancel" to "रद्द करें",
    "Save" to "सहेजें",
    "Save changes" to "बदलाव सहेजें",
    "Save name" to "नाम सहेजें",
    "Edit" to "बदलें",
    "Delete" to "मिटाएँ",
    "Remove" to "हटाएँ",
    "Done" to "हो गया",
    "Retry" to "फिर कोशिश करें",
    "Try again" to "फिर कोशिश करें",
    "Refresh" to "रीफ़्रेश करें",
    "Loading..." to "लोड हो रहा है...",
    "Loading…" to "लोड हो रहा है…",
    "Search" to "खोजें",
    "Search products" to "उत्पाद खोजें",
    "Search by voice" to "आवाज़ से खोजें",
    "Voice search" to "आवाज़ से खोजें",
    "Voice search is not available on this device" to "इस डिवाइस पर आवाज़ से खोज उपलब्ध नहीं है",
    "Hide search" to "खोज छिपाएँ",
    "Clear" to "साफ़ करें",
    "Clear search" to "खोज साफ़ करें",
    "Clear cart" to "कार्ट साफ़ करें",
    "Keep items" to "सामान रखें",
    "Apply" to "लागू करें",
    "Continue" to "जारी रखें",
    "More" to "और",
    "See All" to "सभी देखें",
    "See all" to "सभी देखें",
    "View all" to "सभी देखें",
    "View Details" to "विवरण देखें",
    "Share product" to "उत्पाद साझा करें",

    // Listing, sorting and availability.
    "All" to "सभी",
    "All products" to "सभी उत्पाद",
    "Products" to "उत्पाद",
    "Product" to "उत्पाद",
    "Product details" to "उत्पाद का विवरण",
    "Sort" to "क्रमबद्ध करें",
    "Default" to "डिफ़ॉल्ट",
    "Name: A to Z" to "नाम: अ से ज्ञ",
    "Price: Low to High" to "कीमत: कम से ज़्यादा",
    "Price: High to Low" to "कीमत: ज़्यादा से कम",
    "Price ↑" to "कीमत ↑",
    "Price ↓" to "कीमत ↓",
    "Filter" to "फ़िल्टर",
    "In stock only" to "केवल स्टॉक में",
    "In stock" to "स्टॉक में",
    "Out of stock" to "स्टॉक ख़त्म",
    "Notify me when back in stock" to "स्टॉक आने पर मुझे सूचित करें",
    "You'll be notified · tap to cancel" to "आपको सूचित किया जाएगा · रद्द करने के लिए दबाएँ",
    "Sign in to get restock alerts." to "स्टॉक अलर्ट पाने के लिए साइन इन करें।",
    "Could not check your restock alert." to "आपका स्टॉक अलर्ट जाँचा नहीं जा सका।",
    "Could not check your restock alert. Check your connection." to
        "आपका स्टॉक अलर्ट जाँचा नहीं जा सका। कनेक्शन जाँचें।",
    "Could not update your restock alert. Check your connection." to
        "आपका स्टॉक अलर्ट बदला नहीं जा सका। कनेक्शन जाँचें।",
    "Could not update your restock alert." to "आपका स्टॉक अलर्ट बदला नहीं जा सका।",
    "Only a few left" to "कुछ ही बचे हैं",
    "Currently unavailable" to "अभी उपलब्ध नहीं",
    "Not available" to "उपलब्ध नहीं",
    "ADD" to "जोड़ें",
    "Add" to "जोड़ें",
    // Labels that keep a leading space after the plus icon.
    " Add" to " जोड़ें",
    "Choose weight" to "वज़न चुनें",
    "Quantity" to "मात्रा",
    "Decrease quantity" to "मात्रा घटाएँ",
    "Increase quantity" to "मात्रा बढ़ाएँ",
    "No items found" to "कोई सामान नहीं मिला",
    "No categories yet" to "अभी कोई श्रेणी नहीं",
    "Everything in this category is out of stock right now." to
        "इस श्रेणी का सारा सामान अभी स्टॉक में नहीं है।",
    "There are no items in this category right now." to
        "इस श्रेणी में अभी कोई सामान नहीं है।",
    "Request this item" to "यह सामान माँगें",
    "Request it" to "यह माँगें",
    "See all results" to "सभी नतीजे देखें",
    "Request an item" to "सामान का अनुरोध करें",
    "Search for milk, atta, snacks…" to "दूध, आटा, स्नैक्स खोजें…",
    "Categories added from the store dashboard will appear here automatically." to
        "स्टोर डैशबोर्ड से जोड़ी गई श्रेणियाँ यहाँ अपने आप दिखेंगी।",
    "Browse the full range from the store" to "स्टोर की पूरी रेंज देखें",
    "Shop by Category" to "श्रेणी से खरीदें",
    "More categories" to "और श्रेणियाँ",
    "Pack size" to "पैक का आकार",
    "Unit" to "इकाई",
    "Sold by weight" to "वज़न से बिकता है",
    "Minimum" to "न्यूनतम",
    "Maximum" to "अधिकतम",
    "Description" to "विवरण",
    "Price" to "कीमत",
    "MRP" to "एमआरपी",
    "OFF" to "छूट",

    // Home.
    "Buy Again" to "फिर से खरीदें",
    "Quality Assured" to "गुणवत्ता आश्वासन",
    // The capability strip labels are two-line strings, so the key carries the newline.
    "Wide\nRange" to "विविध\nविकल्प",
    "Local\nDelivery" to "स्थानीय\nडिलीवरी",
    "Secure\nOrders" to "सुरक्षित\nऑर्डर",
    "Quality\nAssured" to "गुणवत्ता\nआश्वासन",
    "Products meet quality standards" to "उत्पाद गुणवत्ता मानकों को पूरा करते हैं",
    "From every aisle" to "हर श्रेणी से",
    "A pick from each category, in stock today" to
        "हर श्रेणी से एक चुनिंदा सामान, आज स्टॉक में",
    "More to explore" to "और खोजें",
    "More from the store" to "स्टोर से और",
    "Fresh groceries • Daily essentials • Local delivery" to
        "ताज़ा किराना • रोज़ की ज़रूरतें • स्थानीय डिलीवरी",
    "Freshness at your doorstep" to "ताज़गी आपके दरवाज़े पर",
    "Daily Essentials at Great Prices" to "रोज़ की ज़रूरतें, बढ़िया दामों पर",
    "Your local store for everyday needs" to "रोज़ की ज़रूरतों के लिए आपका स्थानीय स्टोर",
    "Fast local delivery" to "तेज़ स्थानीय डिलीवरी",
    "Same-day delivery" to "उसी दिन डिलीवरी",
    "Safe and verified orders" to "सुरक्षित और सत्यापित ऑर्डर",
    "Wide catalogue selection" to "विस्तृत कैटलॉग",
    "100% Safe & Hygienic" to "100% सुरक्षित और स्वच्छ",
    "Hyperlocal Local Delivery" to "हाइपरलोकल डिलीवरी",
    "Provision Store" to "प्रोविज़न स्टोर",
    "Store Open" to "स्टोर खुला है",
    "Store Closed" to "स्टोर बंद है",
    "Store is Closed" to "स्टोर बंद है",
    "OPEN" to "खुला",
    "CLOSED" to "बंद",
    // `estimated_window_text` is store-entered, like a product name: the seeded text is
    // not translated here, so a store that writes its own window is never overridden.
    "Timing confirmed by the store" to "समय की पुष्टि स्टोर करेगा",
    "Delivered tomorrow" to "कल डिलीवरी",
    "You can order now for a delivery window the store confirms at checkout." to
        "आप अभी ऑर्डर कर सकते हैं; डिलीवरी का समय स्टोर चेकआउट पर बताएगा।",
    "You can browse the store and keep your basket. Orders are taken when it reopens." to
        "आप स्टोर देख सकते हैं और बास्केट रख सकते हैं। स्टोर खुलने पर ऑर्डर लिए जाएँगे।",
    "Your basket is kept. Checkout opens again when the store reopens." to
        "आपका बास्केट सुरक्षित है। स्टोर खुलने पर चेकआउट फिर शुरू होगा।",
    "You can still add this to your basket. Checkout opens when the store reopens." to
        "आप इसे अभी भी बास्केट में जोड़ सकते हैं। स्टोर खुलने पर चेकआउट खुलेगा।",
    "Prices, availability and delivery timing are confirmed by the store. Invoices are issued from the store's billing system." to
        "कीमत, उपलब्धता और डिलीवरी का समय स्टोर की ओर से तय होता है। बिल स्टोर के बिलिंग सिस्टम से जारी होता है।",

    // Cart and checkout.
    "Your Cart" to "आपका कार्ट",
    "Your cart is empty" to "आपका कार्ट खाली है",
    "Browse the store and add the groceries you need. They will be waiting here for checkout." to
        "स्टोर देखें और ज़रूरी किराना जोड़ें। चेकआउट के लिए वे यहाँ तैयार रहेंगे।",
    "Start shopping" to "खरीदारी शुरू करें",
    "Clear your cart?" to "अपना कार्ट साफ़ करें?",
    "All items will be removed. This cannot be undone." to
        "सारा सामान हट जाएगा। इसे वापस नहीं लाया जा सकता।",
    "Apply Coupon" to "कूपन लागू करें",
    "See coupons" to "कूपन देखें",
    "Tap to apply" to "लागू करने के लिए टैप करें",
    "Available coupons" to "उपलब्ध कूपन",
    "Loading available coupons…" to "उपलब्ध कूपन लोड हो रहे हैं…",
    "No coupons available right now." to "अभी कोई कूपन उपलब्ध नहीं है।",
    "Retry coupons" to "कूपन फिर से लोड करें",
    "Not eligible for this basket" to "इस बास्केट पर लागू नहीं",
    "You can use this coupon once. It is saved with your coupons." to
        "यह कूपन एक बार इस्तेमाल हो सकता है। यह आपके कूपनों में सहेजा गया है।",
    "Enter a coupon code" to "कूपन कोड दर्ज करें",
    "Enter code" to "कोड दर्ज करें",
    "Remove coupon" to "कूपन हटाएँ",
    "Free item" to "मुफ़्त सामान",
    "Choose your free item" to "अपना मुफ़्त सामान चुनें",
    "Pick one gift" to "एक उपहार चुनें",
    "Free item added to your order" to "आपके ऑर्डर में मुफ़्त सामान जोड़ा गया",
    "Selected as your free item" to "आपके मुफ़्त सामान के रूप में चुना गया",
    "FREE" to "मुफ़्त",
    "Some items need attention" to "कुछ सामानों पर ध्यान दें",
    "Reduce the quantity or remove these items to continue to checkout." to
        "चेकआउट जारी रखने के लिए मात्रा घटाएँ या ये सामान हटाएँ।",
    "Go back to your cart to remove or adjust them before placing the order." to
        "ऑर्डर करने से पहले उन्हें हटाने या बदलने के लिए कार्ट में वापस जाएँ।",
    "Slide to Checkout" to "चेकआउट के लिए स्लाइड करें",
    "Slide to Place Order" to "ऑर्डर के लिए स्लाइड करें",
    "Slide right, or double-tap to activate" to "दाईं ओर स्लाइड करें, या सक्रिय करने के लिए दो बार टैप करें",
    "Could not update your total. Check your connection." to
        "आपका कुल अपडेट नहीं हो सका। अपना कनेक्शन जाँचें।",
    "Retry total" to "कुल फिर लाएँ",
    "Delivery charge and total could not be loaded. Check your connection and try again." to
        "डिलीवरी शुल्क और कुल लोड नहीं हो सके। कनेक्शन जाँचें और फिर कोशिश करें।",
    "Your total could not be loaded. Check your connection and try again." to
        "आपका कुल लोड नहीं हो सका। कनेक्शन जाँचें और फिर कोशिश करें।",
    "Checkout" to "चेकआउट",
    "Place order" to "ऑर्डर करें",
    "Order placed" to "ऑर्डर हो गया",
    "Order placed!" to "ऑर्डर हो गया!",
    "Order review" to "ऑर्डर की समीक्षा",
    "Review order" to "ऑर्डर देखें",
    "Review" to "समीक्षा",
    "Delivery option" to "डिलीवरी विकल्प",
    "Delivery address" to "डिलीवरी का पता",
    "Delivery instructions (optional)" to "डिलीवरी के निर्देश (वैकल्पिक)",
    "Payment method" to "भुगतान का तरीका",
    "Payment" to "भुगतान",
    "Delivery" to "डिलीवरी",
    "Payment & instructions" to "भुगतान और निर्देश",
    "Cash on Delivery" to "कैश ऑन डिलीवरी",
    "Cash on Delivery (COD)" to "कैश ऑन डिलीवरी (COD)",
    "Cash on Delivery only" to "केवल कैश ऑन डिलीवरी",
    "Cash on Delivery / online" to "कैश ऑन डिलीवरी / ऑनलाइन",
    "Change delivery address" to "डिलीवरी का पता बदलें",
    "Pay at your door when the order arrives" to "ऑर्डर आने पर दरवाज़े पर भुगतान करें",
    "Pay cash on delivery. The store confirms every order before packing." to
        "डिलीवरी पर नकद भुगतान करें। स्टोर पैकिंग से पहले हर ऑर्डर की पुष्टि करता है।",
    "Pay in cash when groceries arrive at your doorstep." to
        "किराना दरवाज़े पर आने पर नकद भुगतान करें।",
    "Online payment" to "ऑनलाइन भुगतान",
    "Not available yet. Use Cash on Delivery." to
        "अभी उपलब्ध नहीं। कैश ऑन डिलीवरी चुनें।",
    "Item Total" to "सामान का कुल",
    "Total" to "कुल",
    "Total Payable" to "कुल देय",
    "Delivery Charges" to "डिलीवरी शुल्क",
    "Free delivery" to "मुफ़्त डिलीवरी",
    "Free delivery unlocked" to "मुफ़्त डिलीवरी अनलॉक",
    "Free delivery above" to "यहाँ से ऊपर मुफ़्त डिलीवरी",
    "Tax" to "टैक्स",
    "Discount" to "छूट",
    "You Save" to "आपकी बचत",
    "Your items" to "आपका सामान",
    "Your items are being packed right now." to "आपका सामान अभी पैक हो रहा है।",
    "Add groceries to your cart before checking out." to
        "चेकआउट से पहले अपने कार्ट में किराना जोड़ें।",
    "Add or select a delivery address." to "डिलीवरी का पता जोड़ें या चुनें।",
    "Add delivery address" to "डिलीवरी का पता जोड़ें",
    "Enter address manually" to "पता खुद भरें",
    "Add the address where you want your groceries delivered." to
        "वह पता जोड़ें जहाँ आपको किराना चाहिए।",
    "Add a delivery address once and reuse it for every order." to
        "एक बार डिलीवरी का पता जोड़ें और हर ऑर्डर में इस्तेमाल करें।",
    "Set as default" to "डिफ़ॉल्ट बनाएँ",
    "Make this my default delivery address" to "इसे मेरा डिफ़ॉल्ट डिलीवरी पता बनाएँ",
    "Label (Home, Work)" to "लेबल (घर, दफ़्तर)",
    "Recipient name *" to "प्राप्तकर्ता का नाम *",
    "Contact mobile number *" to "संपर्क मोबाइल नंबर *",
    "PIN code *" to "पिन कोड *",
    "City *" to "शहर *",
    "State *" to "राज्य *",
    "Address" to "पता",
    "Area (optional)" to "क्षेत्र (वैकल्पिक)",
    "Landmark (optional)" to "लैंडमार्क (वैकल्पिक)",
    "Save address" to "पता सहेजें",
    "Add another address" to "दूसरा पता जोड़ें",
    "Saved addresses" to "सहेजे गए पते",
    "No saved addresses yet. Add one so checkout is faster." to
        "अभी कोई पता नहीं है। एक जोड़ें ताकि चेकआउट तेज़ हो।",
    "Delete address?" to "पता मिटाएँ?",
    "Use my current location" to "मेरी वर्तमान लोकेशन इस्तेमाल करें",
    "Use my current location to fill the delivery address" to
        "डिलीवरी का पता भरने के लिए मेरी वर्तमान लोकेशन इस्तेमाल करें",
    "Show the delivery area around my live location" to
        "मेरी लाइव लोकेशन के आसपास का डिलीवरी क्षेत्र दिखाएँ",
    "Live location is required to save this address. Turn on GPS and tap \"Use my current location\"." to
        "यह पता सहेजने के लिए लाइव लोकेशन ज़रूरी है। GPS चालू करें और \"मेरी वर्तमान लोकेशन इस्तेमाल करें\" दबाएँ।",
    "Live location is required. Turn on GPS and tap \"Use my current location\"." to
        "लाइव लोकेशन ज़रूरी है। GPS चालू करें और \"मेरी वर्तमान लोकेशन इस्तेमाल करें\" दबाएँ।",
    "Live location is required to save an address. Allow location access and try again." to
        "पता सहेजने के लिए लाइव लोकेशन ज़रूरी है। लोकेशन की अनुमति दें और फिर कोशिश करें।",
    "Tap the locate button to get a fresh live location." to
        "नई लाइव लोकेशन पाने के लिए लोकेट बटन दबाएँ।",
    "Live location" to "लाइव लोकेशन",
    "Adjusted on the map" to "मैप पर बदला गया",
    "Delivery area around your live location" to
        "आपकी लाइव लोकेशन के आसपास का डिलीवरी क्षेत्र",
    "Hide the map" to "मैप छिपाएँ",
    "Hide the delivery area map" to "डिलीवरी क्षेत्र का मैप छिपाएँ",
    "Centre the map on my current location" to "मैप को मेरी वर्तमान लोकेशन पर केंद्रित करें",
    "Finding your location..." to "आपकी लोकेशन ढूँढी जा रही है...",
    "Finding your location…" to "आपकी लोकेशन ढूँढी जा रही है…",
    "Could not get your current location." to "आपकी वर्तमान लोकेशन नहीं मिल सकी।",
    "Could not get your location. Check GPS and try again." to
        "आपकी लोकेशन नहीं मिल सकी। GPS जाँचें और फिर कोशिश करें।",
    "Location permission is required." to "लोकेशन की अनुमति ज़रूरी है।",
    "We deliver here" to "हम यहाँ डिलीवरी करते हैं",
    "We do not deliver to this PIN yet" to "हम अभी इस पिन पर डिलीवरी नहीं करते",
    "Enter the PIN code to check delivery for this spot." to
        "इस जगह की डिलीवरी जाँचने के लिए पिन कोड दर्ज करें।",
    "Search an area or PIN code" to "क्षेत्र या पिन कोड खोजें",
    "Checking this spot…" to "यह जगह जाँची जा रही है…",
    "Could not check this spot" to "यह जगह जाँची नहीं जा सकी",
    "Could not check delivery for this spot." to "इस जगह की डिलीवरी जाँची नहीं जा सकी।",
    "No delivery areas are published yet, so the map shows no shading." to
        "अभी कोई डिलीवरी क्षेत्र प्रकाशित नहीं है, इसलिए मैप पर कोई छाया नहीं है।",
    "Delivery areas could not be loaded." to "डिलीवरी क्षेत्र लोड नहीं हो सके।",
    "Delivery location map. Shows the area around your live location." to
        "डिलीवरी लोकेशन मैप। आपकी लाइव लोकेशन के आसपास का क्षेत्र दिखाता है।",
    "Completes the areas and PIN codes we serve - not street addresses." to
        "हमारे सेवा क्षेत्र और पिन कोड पूरे करता है - गली का पता नहीं।",

    // Orders.
    "My Orders" to "मेरे ऑर्डर",
    "Current" to "चालू",
    "Previous" to "पिछले",
    "Live order" to "चालू ऑर्डर",
    "Item subtotal" to "सामान की राशि",
    "Coupon discount" to "कूपन छूट",
    "Delivery fee" to "डिलीवरी शुल्क",
    "Modify order" to "ऑर्डर बदलें",
    "Edit items" to "सामान बदलें",
    "Add items" to "सामान जोड़ें",
    "Close add items" to "सामान जोड़ना बंद करें",
    "Discard changes?" to "बदलाव छोड़ दें?",
    "Your order stays as it was." to "आपका ऑर्डर पहले जैसा ही रहेगा।",
    "Discard" to "छोड़ दें",
    "Keep editing" to "बदलाव जारी रखें",
    "You can change items until the store accepts this order. Prices and totals are recalculated by the store when you save." to
        "स्टोर के ऑर्डर स्वीकार करने तक आप सामान बदल सकते हैं। सेव करने पर कीमतें और कुल राशि स्टोर दोबारा जोड़ता है।",
    "Loading item details…" to "सामान की जानकारी लोड हो रही है…",
    "Loading products…" to "उत्पाद लोड हो रहे हैं…",
    "This item is no longer available. Remove it to continue." to
        "यह सामान अब उपलब्ध नहीं है। आगे बढ़ने के लिए इसे हटाएँ।",
    "Maximum available quantity reached." to "उपलब्ध अधिकतम मात्रा हो गई है।",
    "Change weight" to "वज़न बदलें",
    "That weight is not available for this item." to "इस सामान के लिए यह वज़न उपलब्ध नहीं है।",
    "No extra stock available — you can keep or lower this quantity." to
        "और स्टॉक नहीं है — आप यही मात्रा रख सकते हैं या घटा सकते हैं।",
    "Your order needs at least one item. Add an item to continue." to
        "ऑर्डर में कम से कम एक सामान ज़रूरी है। आगे बढ़ने के लिए सामान जोड़ें।",
    "Free item on this order" to "इस ऑर्डर का मुफ़्त सामान",
    "Kept while your coupon still applies." to "कूपन लागू रहने तक यह बना रहेगा।",
    "Unavailable items (will be removed)" to "अनुपलब्ध सामान (हटा दिया जाएगा)",
    "Order updated." to "ऑर्डर बदल दिया गया।",
    "This order can no longer be changed" to "यह ऑर्डर अब बदला नहीं जा सकता",
    "The store has already started on it. You can still follow its progress." to
        "स्टोर ने इस पर काम शुरू कर दिया है। आप इसकी प्रगति देख सकते हैं।",
    "Could not update the order. Please try again." to
        "ऑर्डर नहीं बदला जा सका। कृपया फिर कोशिश करें।",
    "Cancelled" to "रद्द किया गया",
    "Rejected" to "अस्वीकृत",
    "No orders yet" to "अभी कोई ऑर्डर नहीं",
    "No active orders" to "कोई सक्रिय ऑर्डर नहीं",
    "No previous orders" to "कोई पिछला ऑर्डर नहीं",
    "Your placed orders will appear here with live status updates." to
        "आपके ऑर्डर यहाँ लाइव स्थिति के साथ दिखेंगे।",
    "Your completed and cancelled orders will be saved here." to
        "आपके पूरे और रद्द किए गए ऑर्डर यहाँ सहेजे जाएँगे।",
    "Track your order" to "अपना ऑर्डर ट्रैक करें",
    "Track order" to "ऑर्डर ट्रैक करें",
    "Track Order" to "ऑर्डर ट्रैक करें",
    "Order progress" to "ऑर्डर की प्रगति",
    "Statuses refresh automatically. You can close this screen any time." to
        "स्थिति अपने आप अपडेट होती है। आप यह स्क्रीन कभी भी बंद कर सकते हैं।",
    "We have received your order. The store will confirm it shortly." to
        "हमें आपका ऑर्डर मिल गया है। स्टोर जल्द पुष्टि करेगा।",
    "The store has accepted your order and will start packing it." to
        "स्टोर ने आपका ऑर्डर स्वीकार कर लिया है और पैकिंग शुरू करेगा।",
    "Your order is packed and waiting for a delivery partner." to
        "आपका ऑर्डर पैक हो चुका है और डिलीवरी पार्टनर का इंतज़ार कर रहा है।",
    "Your order is on its way. Please keep your phone nearby." to
        "आपका ऑर्डर रास्ते में है। कृपया अपना फ़ोन पास रखें।",
    "Your order has been delivered. Thank you for shopping with us." to
        "आपका ऑर्डर पहुँच गया है। हमारे साथ खरीदारी के लिए धन्यवाद।",
    "This order was cancelled. Any amount due will not be collected." to
        "यह ऑर्डर रद्द कर दिया गया है। कोई भी बकाया राशि नहीं ली जाएगी।",
    "Delivery failed" to "डिलीवरी नहीं हो सकी",
    "Delivery could not be completed. Please contact the store for next steps." to
        "डिलीवरी पूरी नहीं हो सकी। अगले कदम के लिए स्टोर से संपर्क करें।",
    "Order cancelled" to "ऑर्डर रद्द हुआ",
    "Order confirmed" to "ऑर्डर की पुष्टि हुई",
    "Order rejected" to "ऑर्डर अस्वीकृत",
    "Order not found" to "ऑर्डर नहीं मिला",
    "Pending review" to "समीक्षा बाकी",
    "Accepted" to "स्वीकार किया गया",
    "Preparing" to "तैयार हो रहा है",
    "Preparing your order" to "आपका ऑर्डर तैयार हो रहा है",
    "Ready for dispatch" to "भेजने के लिए तैयार",
    "On the way to you" to "आपकी ओर रास्ते में",
    "Out for delivery" to "डिलीवरी के लिए निकला",
    "Delivered" to "पहुँचा दिया",
    "Removed" to "हटाया गया",
    "Not enough in stock" to "स्टॉक में कम था",
    "Damaged" to "ख़राब था",
    "Expired" to "तारीख़ निकल गई थी",
    "Waiting" to "इंतज़ार",
    "Waiting for a delivery partner to be assigned." to
        "डिलीवरी पार्टनर के असाइन होने का इंतज़ार है।",
    "In progress" to "जारी है",
    "Working" to "चल रहा है",
    "Cancel order" to "ऑर्डर रद्द करें",
    "Keep order" to "ऑर्डर रखें",
    "Cancelling..." to "रद्द हो रहा है...",
    "Could not cancel the order." to "ऑर्डर रद्द नहीं हो सका।",
    "Could not cancel the order. Please try again." to
        "ऑर्डर रद्द नहीं हो सका। कृपया फिर कोशिश करें।",
    "Could not load orders. Check your connection and try again." to
        "ऑर्डर लोड नहीं हो सके। कनेक्शन जाँचें और फिर कोशिश करें।",
    "Could not load orders. Please try again." to
        "ऑर्डर लोड नहीं हो सके। कृपया फिर कोशिश करें।",
    "Refresh order status" to "ऑर्डर की स्थिति रीफ़्रेश करें",
    "Refresh orders" to "ऑर्डर रीफ़्रेश करें",
    "Sign in to see your orders." to "अपने ऑर्डर देखने के लिए साइन इन करें।",
    "Your session expired. Sign in again to see your orders." to
        "आपका सेशन खत्म हो गया। ऑर्डर देखने के लिए फिर साइन इन करें।",
    "Sign in again to cancel this order." to "यह ऑर्डर रद्द करने के लिए फिर साइन इन करें।",
    "This cannot be undone. The store will see the cancellation immediately." to
        "इसे वापस नहीं लाया जा सकता। स्टोर को रद्द करने की जानकारी तुरंत मिलेगी।",
    "How was this order?" to "यह ऑर्डर कैसा रहा?",
    "Rate order" to "ऑर्डर को रेट करें",
    "Send review" to "समीक्षा भेजें",
    "Thanks for reviewing your order." to "ऑर्डर की समीक्षा के लिए धन्यवाद।",
    "Sending..." to "भेजा जा रहा है...",
    "Note (optional)" to "टिप्पणी (वैकल्पिक)",
    "Final bill" to "अंतिम बिल",
    "Issued by the store at billing" to "बिलिंग के समय स्टोर द्वारा जारी",
    "The store confirms availability and issues the final bill at billing. You pay in cash on delivery." to
        "स्टोर उपलब्धता की पुष्टि करता है और बिलिंग पर अंतिम बिल देता है। भुगतान डिलीवरी पर नकद में करें।",

    // Profile, authentication and account.
    "Profile & account" to "प्रोफ़ाइल और खाता",
    "Contact" to "संपर्क",
    "Support Phone" to "सहायता फ़ोन",
    "Sign In / Create Account" to "साइन इन / खाता बनाएँ",
    "Sign in" to "साइन इन",
    "Sign in or create an account" to "साइन इन करें या खाता बनाएँ",
    "Sign in to continue" to "जारी रखने के लिए साइन इन करें",
    "Sign in to manage your account" to "अपना खाता संभालने के लिए साइन इन करें",
    "Sign in to place orders and view order history." to
        "ऑर्डर करने और ऑर्डर इतिहास देखने के लिए साइन इन करें।",
    "Sign in to place your order. Guest checkout is not available." to
        "ऑर्डर करने के लिए साइन इन करें। बिना खाते के चेकआउट उपलब्ध नहीं है।",
    "Sign in to save addresses for faster checkout." to
        "तेज़ चेकआउट के लिए पते सहेजने हेतु साइन इन करें।",
    "Sign out" to "साइन आउट",
    "Sign out?" to "साइन आउट करें?",
    "Signing in requires an existing account. New customers can create one with a mobile number. Guest browsing is not available." to
        "साइन इन के लिए मौजूदा खाता ज़रूरी है। नए ग्राहक मोबाइल नंबर से खाता बना सकते हैं। बिना खाते के ब्राउज़िंग उपलब्ध नहीं है।",
    "Create account" to "खाता बनाएँ",
    "Create your account" to "अपना खाता बनाएँ",
    "Create your customer account" to "अपना ग्राहक खाता बनाएँ",
    "Set up your account" to "अपना खाता सेट करें",
    "Already have an account? Sign in" to "पहले से खाता है? साइन इन करें",
    "New customer? Create an account" to "नए ग्राहक? खाता बनाएँ",
    "Mobile number" to "मोबाइल नंबर",
    "Mobile number *" to "मोबाइल नंबर *",
    "Your name" to "आपका नाम",
    "Full name" to "पूरा नाम",
    "Full name *" to "पूरा नाम *",
    "Name" to "नाम",
    "Enter your name." to "अपना नाम दर्ज करें।",
    "Save your name first." to "पहले अपना नाम सहेजें।",
    "Name saved" to "नाम सहेजा गया",
    "Update name" to "नाम अपडेट करें",
    "Edit details" to "विवरण बदलें",
    "Complete your profile" to "अपनी प्रोफ़ाइल पूरी करें",
    "Your details and saved addresses" to "आपका विवरण और सहेजे गए पते",
    "Your account and saved addresses" to "आपका खाता और सहेजे गए पते",
    "One-time password" to "वन-टाइम पासवर्ड",
    "Enter the OTP" to "OTP दर्ज करें",
    "Resend OTP" to "OTP फिर भेजें",
    "Change number" to "नंबर बदलें",
    "Use a different mobile number" to "दूसरा मोबाइल नंबर इस्तेमाल करें",
    "Verify and continue" to "सत्यापित करें और आगे बढ़ें",
    "Verify and sign in" to "सत्यापित करें और साइन इन करें",
    "Send OTP" to "OTP भेजें",
    "Send OTP and create account" to "OTP भेजें और खाता बनाएँ",
    "Back to sign in options" to "साइन इन विकल्पों पर वापस",
    "Enter your mobile number and request a new OTP." to
        "अपना मोबाइल नंबर दर्ज करें और नया OTP माँगें।",
    "Enter your mobile number. We will send a one-time password to verify it." to
        "अपना मोबाइल नंबर दर्ज करें। सत्यापन के लिए हम वन-टाइम पासवर्ड भेजेंगे।",
    "One mobile number is enough to order groceries, save delivery addresses and track your orders." to
        "किराना ऑर्डर करने, पते सहेजने और ऑर्डर ट्रैक करने के लिए एक मोबाइल नंबर काफ़ी है।",
    "Indian mobile number. Spaces, hyphens and +91 are accepted." to
        "भारतीय मोबाइल नंबर। स्पेस, हाइफ़न और +91 मान्य हैं।",
    "Enter a valid 10-digit Indian mobile number." to
        "मान्य 10 अंकों का भारतीय मोबाइल नंबर दर्ज करें।",
    "Change password" to "पासवर्ड बदलें",
    "Password" to "पासवर्ड",
    "New password" to "नया पासवर्ड",
    "Confirm new password" to "नया पासवर्ड दोबारा",
    "Save password" to "पासवर्ड सहेजें",
    "Set a new password" to "नया पासवर्ड सेट करें",
    "At least 8 characters." to "कम से कम 8 अक्षर।",
    "Use at least 8 characters." to "कम से कम 8 अक्षर इस्तेमाल करें।",
    "Passwords do not match." to "पासवर्ड मेल नहीं खाते।",
    "Show password" to "पासवर्ड दिखाएँ",
    "Hide password" to "पासवर्ड छिपाएँ",
    "Dark mode" to "डार्क मोड",
    "On · dark colours" to "चालू · गहरे रंग",
    "Off · light colours (default)" to "बंद · हल्के रंग (डिफ़ॉल्ट)",
    "Language" to "भाषा",
    "App labels and messages" to "ऐप के लेबल और संदेश",
    "Notifications" to "सूचनाएँ",
    "Privacy & account" to "गोपनीयता और खाता",
    "Privacy policy" to "गोपनीयता नीति",
    "Terms of use" to "उपयोग की शर्तें",
    "Account deletion" to "खाता हटाना",
    "Account deletion help" to "खाता हटाने में सहायता",
    "Delete account" to "खाता मिटाएँ",
    "Delete my account" to "मेरा खाता मिटाएँ",
    "Delete your account?" to "अपना खाता मिटाएँ?",
    "Deleting..." to "मिटाया जा रहा है...",
    "Keep account" to "खाता रखें",
    "Type DELETE to confirm" to "पुष्टि के लिए DELETE लिखें",
    "Your mobile number is verified and used to sign in. Change the contact number on an address instead." to
        "आपका मोबाइल नंबर सत्यापित है और साइन इन के लिए इस्तेमाल होता है। संपर्क नंबर पते में बदलें।",
    "Not signed in" to "साइन इन नहीं हैं",
    "Signed in as" to "इस रूप में साइन इन",
    "Loading your account…" to "आपका खाता लोड हो रहा है…",
    "Your saved addresses, phone number, name and notifications will be removed. " to
        "आपके सहेजे गए पते, फ़ोन नंबर, नाम और सूचनाएँ हटा दी जाएँगी। ",
    "Completed order and bill amounts are retained for accounting in an anonymised form." to
        "पूरे किए गए ऑर्डर और बिल की राशि लेखांकन के लिए बिना नाम के सुरक्षित रखी जाती है।",

    // Favourites and requests.
    "Favourites" to "पसंदीदा",
    "No favourites yet" to "अभी कोई पसंदीदा नहीं",
    "Tap the heart on a product to save it here." to
        "यहाँ सहेजने के लिए किसी उत्पाद पर दिल के निशान को टैप करें।",
    "Add to favourites" to "पसंदीदा में जोड़ें",
    "Remove from favourites" to "पसंदीदा से हटाएँ",
    "Your requests" to "आपके अनुरोध",
    "New request" to "नया अनुरोध",
    "No requests yet. Anything you ask for will appear here with the store's reply." to
        "अभी कोई अनुरोध नहीं। आप जो भी माँगेंगे, उसका जवाब यहाँ दिखेगा।",
    "Ask the store to start selling an item it does not stock yet. " to
        "स्टोर से ऐसा सामान बेचने के लिए कहें जो अभी उसके पास नहीं है। ",
    "Once accepted, the store adds it to the catalogue and you can order it." to
        "स्वीकार होने पर स्टोर इसे कैटलॉग में जोड़ देगा और आप ऑर्डर कर सकेंगे।",
    "Send request" to "अनुरोध भेजें",
    "Item name" to "सामान का नाम",
    "Brand, size or why you need it" to "ब्रांड, साइज़ या आपको इसकी ज़रूरत क्यों है",
    "Quantity (optional)" to "मात्रा (वैकल्पिक)",
    "Comment (optional)" to "टिप्पणी (वैकल्पिक)",
    "Request sent. The store will review it." to "अनुरोध भेज दिया गया। स्टोर इसकी समीक्षा करेगा।",
    "Request updated." to "अनुरोध अपडेट हुआ।",
    "Added to store" to "स्टोर में जोड़ा गया",
    "Store reply: " to "स्टोर का जवाब: ",

    // Forms and validation.
    "Required" to "ज़रूरी",
    "Optional" to "वैकल्पिक",
    "Reason (optional)" to "कारण (वैकल्पिक)",
    "Attach photo" to "फ़ोटो जोड़ें",
    "Photo for the store (optional)" to "स्टोर के लिए फ़ोटो (वैकल्पिक)",
    "Attach a handwritten list or a picture of what you need. Staff see it with your order." to
        "हाथ से लिखी सूची या ज़रूरी सामान की फ़ोटो जोड़ें। स्टोर के कर्मचारी इसे आपके ऑर्डर के साथ देखेंगे।",
    "Photo attached to your order." to "आपके ऑर्डर के साथ फ़ोटो जोड़ी गई।",
    "Change photo" to "फ़ोटो बदलें",
    "Uploading photo…" to "फ़ोटो अपलोड हो रही है…",
    "Could not read that photo." to "वह फ़ोटो पढ़ी नहीं जा सकी।",
    "Could not read the selected file." to "चुनी गई फ़ाइल पढ़ी नहीं जा सकी।",
    "The file is larger than 50 MB." to "फ़ाइल 50 MB से बड़ी है।",
    "Loading product image" to "उत्पाद की छवि लोड हो रही है",
    "Image unavailable" to "छवि उपलब्ध नहीं",
    "Item #" to "सामान #",
    "Total weight" to "कुल वज़न",
    "Grams (g)" to "ग्राम (g)",
    "Kilograms (kg)" to "किलोग्राम (kg)",
    "Quick selection" to "तुरंत चुनें",
    "Confirm & add to basket" to "पुष्टि करें और बास्केट में जोड़ें",
    "In cart · " to "कार्ट में · ",
    "Add to Cart · " to "कार्ट में जोड़ें · ",
    "View basket" to "बास्केट देखें",
    "Open cart" to "कार्ट खोलें",
    "Open" to "खोलें",
    "Change" to "बदलें",
    "Add new" to "नया जोड़ें",
    " Add new" to " नया जोड़ें",
    "Not added" to "नहीं जोड़ा",
    "Not now" to "अभी नहीं",
    "Coming soon" to "जल्द आ रहा है",
    "Store information could not be loaded." to "स्टोर की जानकारी लोड नहीं हो सकी।",
    "Store information could not be loaded. Check your connection." to
        "स्टोर की जानकारी लोड नहीं हो सकी। कनेक्शन जाँचें।",
    "Reload store details" to "स्टोर विवरण फिर लोड करें",
    "Could not refresh the catalogue. Check your connection and try again." to
        "कैटलॉग रीफ़्रेश नहीं हो सका। कनेक्शन जाँचें और फिर कोशिश करें।",
    "Could not refresh the catalogue. Pull to retry or check your connection." to
        "कैटलॉग रीफ़्रेश नहीं हो सका। फिर कोशिश करने के लिए खींचें या कनेक्शन जाँचें।",
    "Could not load the catalogue" to "कैटलॉग लोड नहीं हो सका",
    "Could not reach the store. Check your connection and try again." to
        "स्टोर से संपर्क नहीं हो सका। कनेक्शन जाँचें और फिर कोशिश करें।",
    "Could not place the order. Please try again." to "ऑर्डर नहीं हो सका। कृपया फिर कोशिश करें।",
    "The store could not accept this order. Please contact the store." to
        "स्टोर यह ऑर्डर स्वीकार नहीं कर सका। कृपया स्टोर से संपर्क करें।",
    "Good to know" to "जानने योग्य",
    "The delivery date is confirmed by the store, not by this app." to
        "डिलीवरी की तारीख स्टोर तय करता है, यह ऐप नहीं।",
    "The store will see the cancellation immediately." to "स्टोर को रद्द करने की जानकारी तुरंत मिलेगी।",
    "This order was cancelled." to "यह ऑर्डर रद्द हो गया।",
    "Any amount due will not be collected." to "कोई भी देय राशि नहीं ली जाएगी।",
    "Your session expired." to "आपका सेशन खत्म हो गया।",
    "Sign in again anytime. Your saved addresses stay with your account." to
        "आप कभी भी फिर साइन इन कर सकते हैं। आपके सहेजे गए पते खाते के साथ रहेंगे।",
    "You can sign in again anytime. Your saved addresses stay with your account." to
        "आप कभी भी फिर साइन इन कर सकते हैं। आपके सहेजे गए पते खाते के साथ रहेंगे।",
    "Some items were unavailable and removed by the store. Your bill has been updated." to
        "कुछ सामान उपलब्ध नहीं थे और स्टोर ने उन्हें हटा दिया। आपका बिल अपडेट कर दिया गया है।",
    "Order #" to "ऑर्डर #",
    "Placed" to "ऑर्डर किया",
    "Order" to "ऑर्डर",

    // Second sweep: customer copy that the first pass missed.
    "Active orders must be completed or cancelled first." to
        "सक्रिय ऑर्डर पहले पूरे या रद्द होने चाहिए।",
    "Customer account" to "ग्राहक खाता",
    "Application Version" to "ऐप संस्करण",
    "Fulfillment Mode" to "डिलीवरी मोड",
    "Your order history" to "आपके ऑर्डर का इतिहास",
    "This account belongs to store staff. Use the Balaji Staff app instead." to
        "यह खाता स्टोर के कर्मचारी का है। इसके बजाय Balaji Staff ऐप इस्तेमाल करें।",
    "Could not load your account" to "आपका खाता लोड नहीं हो सका",
    "Could not load your account." to "आपका खाता लोड नहीं हो सका।",
    "Product unavailable" to "उत्पाद उपलब्ध नहीं",
    "This product may have been removed from the catalogue." to
        "यह उत्पाद कैटलॉग से हटा दिया गया हो सकता है।",
    "Add your name and one delivery address. You can change them later from Profile." to
        "अपना नाम और एक डिलीवरी पता जोड़ें। इन्हें बाद में प्रोफ़ाइल से बदल सकते हैं।",
    "Address added" to "पता जोड़ा गया",
    "Your delivery address is saved." to "आपका डिलीवरी पता सहेजा गया है।",
    "Finding your location" to "आपकी लोकेशन ढूँढी जा रही है",
    "We can fill the street, area and PIN from GPS. Check them, then save." to
        "हम GPS से गली, क्षेत्र और पिन भर सकते हैं। उन्हें जाँचें, फिर सहेजें।",
    "Saving…" to "सहेजा जा रहा है…",
    "1. Your name" to "1. आपका नाम",
    "2. Delivery address" to "2. डिलीवरी का पता",
    "Calculated price" to "गणना की गई कीमत",
    "Choose how you want to continue." to "चुनें कि आप कैसे आगे बढ़ना चाहते हैं।",
    "Enter the mobile number linked to your account." to
        "अपने खाते से जुड़ा मोबाइल नंबर दर्ज करें।",
    "Sign in to your existing account or create a new one with your mobile number." to
        "अपने मौजूदा खाते में साइन इन करें या मोबाइल नंबर से नया खाता बनाएँ।",
    "Close coupon entry" to "कूपन एंट्री बंद करें",
    "Continue to payment" to "भुगतान पर आगे बढ़ें",
    "Deliver to" to "यहाँ डिलीवरी",
    "e.g., Leave at door, call on arrival…" to
        "जैसे: दरवाज़े पर छोड़ें, आने पर कॉल करें…",
    "Edit delivery address" to "डिलीवरी का पता बदलें",
    "Flat / house no. / street *" to "फ्लैट / मकान नं. / गली *",
    "Pick a PIN code we serve, or save the address and check again." to
        "हमारा सेवा वाला पिन कोड चुनें, या पता सहेजकर फिर जाँचें।",
    "Set your delivery address" to "अपना डिलीवरी पता सेट करें",
    "Everyday essentials" to "रोज़ की ज़रूरतें",
    "Shop now" to "अभी खरीदें",
    "Next Day\nDelivery" to "अगले दिन\nडिलीवरी",
    "Loading your orders..." to "आपके ऑर्डर लोड हो रहे हैं...",
    "Loading your order…" to "आपका ऑर्डर लोड हो रहा है…",
    "We could not find this order. Pull the latest list and try again." to
        "यह ऑर्डर नहीं मिला। नई सूची लाएँ और फिर कोशिश करें।",
    "Ready to go" to "भेजने के लिए तैयार",
    "We will update this page as your order moves ahead." to
        "ऑर्डर आगे बढ़ने पर हम यह पेज अपडेट करेंगे।",
    "You don't have any in-progress orders right now." to
        "अभी आपका कोई ऑर्डर चल नहीं रहा है।",
    "e.g. Jaggery block" to "जैसे: गुड़ का ब्लॉक",
    "e.g. 2 kg" to "जैसे: 2 कि.ग्रा.",
    "Searching..." to "खोजा जा रहा है...",
    "delivery" to "डिलीवरी",
    "free above" to "से ऊपर मुफ़्त",

    // Exit confirmation on the home screen (testers' feedback, item 2).
    "Exit the app?" to "ऐप बंद करें?",
    "Do you want to exit the app?" to "क्या आप ऐप बंद करना चाहते हैं?",
    "Exit" to "बाहर निकलें",
    "Stay" to "रुकें",

    // Rate and Share entries in Profile (testers' feedback, items 3 and 4).
    "Rate this app" to "इस ऐप को रेट करें",
    "Share this app" to "इस ऐप को साझा करें",
    "Open Play Store" to "प्ले स्टोर खोलें",
    "Share" to "साझा करें",
    AppPromotion.SHARE_TEMPLATE to
        "मैं अपने स्थानीय बालाजी प्रोविजन स्टोर से इस ऐप पर किराना मँगाता हूँ — " +
            "लाइव कीमतें, असली स्टॉक और कैश ऑन डिलीवरी। यहाँ इंस्टॉल करें: %s",

    // The basket's pay bar and the search box.
    "To pay" to "भुगतान राशि",
    "Add a delivery address" to "डिलीवरी का पता जोड़ें",
    "Add a delivery address before placing the order." to
        "ऑर्डर करने से पहले डिलीवरी का पता जोड़ें।",
    "Recent searches" to "हाल की खोजें",
    "Clear recent searches" to "हाल की खोजें साफ़ करें",

    "Add address" to "पता जोड़ें",
    "Coupon" to "कूपन",
    "Add code" to "कोड डालें",

    // Shopping list.
    "Saved lists" to
        "सेव की गई सूचियाँ",
    "Type or paste your list" to
        "सूची लिखें या पेस्ट करें",
    "chini 2 kg, atta 5 kg, doodh 2" to
        "चीनी 2 किलो, आटा 5 किलो, दूध 2",
    "Speak your list" to
        "सूची बोलें",
    "Listening. Say all your items." to
        "सुन रहे हैं। अपना सारा सामान बोलें।",
    "Tap the microphone to speak" to
        "बोलने के लिए माइक दबाएँ",
    "Like: chini 2 kilo, rusk, bread, doodh 2 packet" to
        "जैसे: चीनी 2 किलो, रस्क, ब्रेड, दूध 2 पैकेट",
    "Allow the microphone to speak your list." to
        "सूची बोलने के लिए माइक की अनुमति दें।",
    "Open settings" to
        "सेटिंग खोलें",
    "No internet connection. Check it and tap the microphone." to
        "इंटरनेट नहीं है। कनेक्शन जाँचें और माइक दबाएँ।",
    "The microphone could not start. Try again, or type your list." to
        "माइक शुरू नहीं हो सका। फिर कोशिश करें या सूची लिखें।",
    "Stop listening" to
        "सुनना बंद करें",
    "Start listening" to
        "सुनना शुरू करें",
    "Not found in the store" to
        "स्टोर में नहीं मिला",
    "Add to list" to
        "सूची में जोड़ें",
    "Add 1 item to list" to
        "1 सामान सूची में जोड़ें",
    "Paste a list" to
        "सूची पेस्ट करें",
    "You bought before" to
        "आपने पहले खरीदा",
    "Add items one by one" to
        "एक-एक करके जोड़ें",
    "e.g. milk" to
        "जैसे दूध",
    "2 or 500 g" to
        "2 या 500 ग्राम",
    "Choose a product" to
        "सामान चुनें",
    "Name this list" to
        "सूची का नाम",
    "Monthly ration" to
        "महीने का राशन",
    "Use" to
        "इस्तेमाल करें",
    "No saved lists yet. Write a list, then save it here to use it again." to
        "अभी कोई सेव सूची नहीं है। सूची लिखें, फिर दोबारा इस्तेमाल के लिए यहाँ सेव करें।",
    "Use this list again" to
        "यह सूची फिर इस्तेमाल करें",
    "Add 1 item to basket" to
        "1 सामान बास्केट में जोड़ें",
    "1 item added to the list." to
        "1 सामान सूची में जुड़ा।",
    "No items found. Try: chini 2 kg, atta 5 kg" to
        "कोई सामान नहीं मिला। जैसे लिखें: चीनी 2 किलो, आटा 5 किलो",
    "List saved." to
        "सूची सेव हो गई।",
    "List cleared." to
        "सूची साफ़ हो गई।",
    "Item removed." to
        "सामान हटाया गया।",
    "Undo" to
        "वापस लाएँ",
    "No matching item in the store." to
        "स्टोर में ऐसा सामान नहीं मिला।",
    "1 item added to basket." to
        "1 सामान बास्केट में जुड़ा।",
    "Nothing can be added yet. Fix the highlighted rows." to
        "अभी कुछ नहीं जोड़ा जा सकता। दिखाई गई पंक्तियाँ ठीक करें।",
    "One by one, or all at once" to
        "एक-एक करके, या एक साथ",
    "Add items one by one here, or paste, type or speak the whole list in the box at the top." to
        "यहाँ एक-एक करके जोड़ें, या ऊपर के बॉक्स में पूरी सूची पेस्ट करें, लिखें या बोलें।",
    "Keep a list under a name, like Monthly ration, and use it again next month." to
        "सूची को नाम देकर रखें, जैसे महीने का राशन, और अगले महीने फिर इस्तेमाल करें।",
    "Selected" to
        "चुना हुआ",

    // Refer & earn.
    AppPromotion.REFERRAL_TEMPLATE to
        "बालाजी प्रोविजन स्टोर से किराना मँगाएँ और पहले ऑर्डर के बाद कूपन पाएँ। " +
            "मेरा रेफ़रल कोड %s है, और यह लिंक इसे अपने आप जोड़ देता है: %s",
    "Share your invite link" to "अपना इनवाइट लिंक भेजें",
    "Your invite link" to "आपका इनवाइट लिंक",
    "A friend who installs the app from your link gets your code added by itself." to
        "आपके लिंक से ऐप इंस्टॉल करने वाले दोस्त के खाते में आपका कोड अपने आप जुड़ जाता है।",
    "Copy your invite link" to "अपना इनवाइट लिंक कॉपी करें",
    "Copy link" to "लिंक कॉपी करें",
    "Share link" to "लिंक भेजें",
    "Invite link copied." to "इनवाइट लिंक कॉपी हो गया।",
    "Share your link. The coupons come after your friend's first order is delivered." to
        "अपना लिंक भेजें। दोस्त का पहला ऑर्डर पहुँचने के बाद कूपन मिलते हैं।",
    "Your friend's invite was added. Your coupon comes after your first order is delivered." to
        "आपके दोस्त का इनवाइट जुड़ गया। पहला ऑर्डर पहुँचने के बाद आपका कूपन मिलेगा।",

    // Signing in.
    "Groceries from your local store" to "आपकी अपनी दुकान से किराना",
    "Enter your mobile number" to "अपना मोबाइल नंबर डालें",
    "New or returning, the same number works. We will send you a code." to
        "नए हों या पुराने, एक ही नंबर काफ़ी है। हम आपको एक कोड भेजेंगे।",
    "Get OTP" to "OTP पाएँ",
    "That code is not right, or it is too old. Check it, or ask for a new one." to
        "यह कोड सही नहीं है या पुराना हो गया है। फिर देखें या नया कोड मँगाएँ।",
    "By continuing you agree to our terms and privacy policy." to
        "आगे बढ़कर आप हमारी शर्तों और गोपनीयता नीति से सहमत होते हैं।",
    "Invited by a friend" to "दोस्त ने बुलाया है",
    "We will add their code when you sign in." to "साइन इन करने पर हम उनका कोड जोड़ देंगे।",
    "Have a referral code?" to "रेफ़रल कोड है?",
    "Referral code (optional)" to "रेफ़रल कोड (ज़रूरी नहीं)",
    "Need help? Call the store" to "मदद चाहिए? दुकान को कॉल करें",
    "You are signed in" to "आप साइन इन हो गए हैं",
    "What is your name?" to "आपका नाम क्या है?",
    "We use it on your orders." to "यह आपके ऑर्डर पर लिखा जाता है।",
    "Start shopping" to "खरीदारी शुरू करें",
    "Refer & earn" to "रेफ़र करें और कमाएँ",
    "Share your code. The coupons come after your friend's first order is delivered." to
        "अपना कोड साझा करें। दोस्त का पहला ऑर्डर पहुँचने के बाद कूपन मिलेंगे।",
    "Your friend gets a coupon too." to "आपके दोस्त को भी कूपन मिलेगा।",
    "Open your basket to see the offer and use the coupon." to "ऑफ़र देखने और कूपन इस्तेमाल करने के लिए बास्केट खोलें।",
    "Refer 1 friend, get a coupon" to "1 दोस्त को जोड़ें, कूपन पाएँ",
    "Earned" to "मिल गया",
    "Your referral code" to "आपका रेफ़रल कोड",
    "Copy code" to "कोड कॉपी करें",
    "Copied" to "कॉपी हो गया",
    "Referral code copied." to "रेफ़रल कोड कॉपी हो गया।",
    "Share code" to "कोड साझा करें",
    "Share referral code" to "रेफ़रल कोड साझा करें",
    "Your referral coupons" to "आपके रेफ़रल कूपन",
    "Have a friend's referral code?" to "दोस्त का रेफ़रल कोड है?",
    "Enter it before your first order arrives. Your coupon comes after that delivery, for your next order." to
        "पहला ऑर्डर पहुँचने से पहले इसे डालें। कूपन उस डिलीवरी के बाद अगले ऑर्डर के लिए मिलेगा।",
    "Referral code" to "रेफ़रल कोड",
    "Save referral code" to "रेफ़रल कोड सेव करें",
    "Enter a valid referral code." to "सही रेफ़रल कोड डालें।",
    "Referral code not found." to "यह रेफ़रल कोड नहीं मिला।",
    "You cannot use your own referral code." to "आप अपना ही रेफ़रल कोड इस्तेमाल नहीं कर सकते।"
)

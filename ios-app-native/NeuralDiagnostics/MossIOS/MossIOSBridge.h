#import <Foundation/Foundation.h>
NS_ASSUME_NONNULL_BEGIN
// Serial diagnostic owner. Only verified local model directories are accepted.
@interface MossIOSBridge : NSObject
@property(nonatomic, readonly) NSInteger sampleRate;
- (nullable instancetype)initWithRoot:(NSURL *)root error:(NSError **)error NS_SWIFT_NAME(init(root:));
- (nullable NSData *)renderText:(NSString *)text cancelled:(BOOL (^)(void))cancelled
                          error:(NSError **)error NS_SWIFT_NAME(render(text:cancelled:));
@end
NS_ASSUME_NONNULL_END
